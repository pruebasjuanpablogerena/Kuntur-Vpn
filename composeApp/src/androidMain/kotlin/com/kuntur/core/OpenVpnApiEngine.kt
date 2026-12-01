package com.kuntur.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.content.ServiceConnection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import com.kuntur.AppContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import kotlin.coroutines.resume

/**
 * Motor para Android: controla la app gratuita y de código abierto «OpenVPN para Android»
 * (de.blinkt.openvpn) por su API oficial. Kuntur le entrega el perfil ya revisado y recibe
 * el estado de la conexión. El túnel lo crea esa app.
 *
 * Los números de transacción siguen el orden de IOpenVPNAPIService.aidl del proyecto
 * (ics-openvpn, rama master): getProfiles=1, startProfile=2, addVPNProfile=3, startVPN=4,
 * prepare=5, prepareVPNService=6, disconnect=7, pause=8, resume=9, registerStatusCallback=10.
 */
internal class OpenVpnApiEngine : VpnEngine {

    private val ctx: Context get() = AppContext.app

    private var binder: IBinder? = null
    private var connection: ServiceConnection? = null
    private var callbackRegistered = false

    @Volatile private var pending: CompletableDeferred<EngineResult>? = null
    @Volatile private var armed = false
    @Volatile private var connectedFlag = false

    override var onLost: (() -> Unit)? = null

    private val diag = ArrayDeque<String>()

    override fun diagnostics(): String = synchronized(diag) { diag.joinToString("\n") }

    private fun note(line: String) = synchronized(diag) {
        diag.addLast(line)
        while (diag.size > 40) diag.removeFirst()
    }

    // ---------------------------------------------------------------- estado

    override fun isTunnelUp(): Boolean {
        if (!connectedFlag) return false
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val net = cm.activeNetwork ?: return false
        return cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    }

    private val callback = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == IBinder.FIRST_CALL_TRANSACTION) {
                // newStatus(uuid, state, message, level): se lee de forma tolerante
                val parts = ArrayList<String>()
                try {
                    data.enforceInterface(CB_DESC)
                    while (data.dataAvail() > 0 && parts.size < 6) parts.add(data.readString() ?: "")
                } catch (_: Exception) {
                }
                handleStatus(parts)
                reply?.writeNoException()
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    private fun handleStatus(parts: List<String>) {
        note(parts.filter { it.isNotBlank() }.joinToString(" | "))
        val state = parts.firstOrNull { it in KNOWN_STATES } ?: ""
        val level = parts.firstOrNull { it.startsWith("LEVEL_") } ?: ""
        when {
            state == "CONNECTED" || level == "LEVEL_CONNECTED" -> {
                if (armed) pending?.complete(EngineResult.Success(0))
            }
            state == "AUTH_FAILED" || level == "LEVEL_AUTH_FAILED" -> {
                if (armed) pending?.complete(EngineResult.Failure("autenticación rechazada"))
            }
            state in LOST_STATES -> {
                if (connectedFlag) {
                    connectedFlag = false
                    onLost?.invoke()
                }
            }
        }
    }

    // ---------------------------------------------------------------- conexión con el servicio

    private fun isInstalled(): Boolean = try {
        ctx.packageManager.getPackageInfo(PKG, 0)
        true
    } catch (_: Exception) {
        false
    }

    private fun signerFingerprint(): String? = try {
        val pm = ctx.packageManager
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(PKG, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(PKG, PackageManager.GET_SIGNATURES).signatures
        }
        sigs?.firstOrNull()?.let { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    } catch (_: Exception) {
        null
    }

    private suspend fun ensureBound(): Boolean {
        if (binder?.isBinderAlive == true) return true
        val ok = withTimeoutOrNull(6_000) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val conn = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                        binder = service
                        callbackRegistered = false
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        binder = null
                        callbackRegistered = false
                    }
                }
                connection = conn
                val intent = Intent(SERVICE_ACTION).setPackage(PKG)
                val started = try {
                    ctx.bindService(intent, conn, Context.BIND_AUTO_CREATE)
                } catch (_: Exception) {
                    false
                }
                if (!started && cont.isActive) cont.resume(false)
            }
        }
        return ok == true && binder != null
    }

    private inline fun transact(code: Int, write: (Parcel) -> Unit, read: (Parcel) -> Unit = {}) {
        val b = binder ?: throw IllegalStateException("Sin conexión con OpenVPN para Android")
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESC)
            write(data)
            b.transact(code, data, reply, 0)
            reply.readException()
            read(reply)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun readIntent(reply: Parcel): Intent? =
        if (reply.readInt() != 0) Intent.CREATOR.createFromParcel(reply) else null

    private suspend fun launchForResult(intent: Intent): Boolean = suspendCancellableCoroutine { cont ->
        val l = AppContext.launcher
        if (l == null) {
            cont.resume(false)
        } else {
            l(intent) { ok -> if (cont.isActive) cont.resume(ok) }
        }
    }

    // ---------------------------------------------------------------- VpnEngine

    override suspend fun connect(server: VpnServer, options: EngineOptions): EngineResult {
        if (!isInstalled()) {
            return EngineResult.Unavailable(
                "Para conectar en Android, Kuntur usa «OpenVPN para Android» (gratis y de código abierto). " +
                    "Instálala y vuelve a pulsar Conectar.",
                needsInstall = true,
            )
        }
        // La firma de la app de OpenVPN se recuerda la primera vez; si cambia, no se conecta.
        val fp = signerFingerprint()
        if (fp != null) {
            val st = createStorage()
            val known = st.getString("ovpnSig")
            if (known == null) {
                st.putString("ovpnSig", fp)
            } else if (known != fp) {
                return EngineResult.Unavailable(
                    "La firma de «OpenVPN para Android» cambió desde la última vez. Por seguridad Kuntur no se conecta. " +
                        "Si la reinstalaste desde otra tienda, borra los datos de Kuntur y vuelve a intentarlo."
                )
            }
        }
        if (!ensureBound()) {
            return EngineResult.Unavailable("No se pudo hablar con OpenVPN para Android. Ábrela una vez y vuelve a intentarlo.")
        }

        // 1) Permiso para que Kuntur controle la app (se pide una sola vez)
        val needApi: Intent? = try {
            withContext(Dispatchers.IO) {
                var i: Intent? = null
                transact(5, { it.writeString(ctx.packageName) }, { r -> i = readIntent(r) })
                i
            }
        } catch (e: Exception) {
            return EngineResult.Unavailable("OpenVPN para Android no respondió (${e.message}). Actualízala e inténtalo de nuevo.")
        }
        if (needApi != null && !launchForResult(needApi)) {
            return EngineResult.Unavailable("No permitiste que Kuntur controle OpenVPN para Android.")
        }

        // 2) Permiso de Android para crear la VPN (también una sola vez)
        val needVpn: Intent? = try {
            withContext(Dispatchers.IO) {
                var i: Intent? = null
                transact(6, {}, { r -> i = readIntent(r) })
                i
            }
        } catch (e: Exception) {
            null
        }
        if (needVpn != null && !launchForResult(needVpn)) {
            return EngineResult.Unavailable("Android necesita tu permiso para crear la VPN.")
        }

        // 3) Limpiar cualquier conexión anterior y registrar el aviso de estado
        connectedFlag = false
        armed = false
        try {
            withContext(Dispatchers.IO) { transact(7, {}) }
            if (!callbackRegistered) {
                withContext(Dispatchers.IO) { transact(10, { it.writeStrongBinder(callback) }) }
                callbackRegistered = true
            }
        } catch (_: Exception) {
        }
        delay(700)

        // 4) Iniciar con el perfil revisado + DNS de seguridad
        val config = ConfigBuilder.build(server.config, options.dns)
        val result = CompletableDeferred<EngineResult>()
        pending = result
        val t0 = System.currentTimeMillis()
        try {
            withContext(Dispatchers.IO) { transact(4, { it.writeString(config) }) }
        } catch (e: Exception) {
            pending = null
            return EngineResult.Failure("no se pudo iniciar (${e.message})")
        }
        armed = true

        val r = withTimeoutOrNull(CONNECT_TIMEOUT_MS) { result.await() }
        armed = false
        pending = null
        return when (r) {
            null -> {
                try { withContext(Dispatchers.IO) { transact(7, {}) } } catch (_: Exception) { }
                EngineResult.Failure("sin respuesta en ${CONNECT_TIMEOUT_MS / 1000} s")
            }
            is EngineResult.Success -> {
                connectedFlag = true
                EngineResult.Success(System.currentTimeMillis() - t0)
            }
            else -> {
                try { withContext(Dispatchers.IO) { transact(7, {}) } } catch (_: Exception) { }
                r
            }
        }
    }

    override suspend fun disconnect() {
        connectedFlag = false
        try {
            withContext(Dispatchers.IO) { transact(7, {}) }
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val PKG = "de.blinkt.openvpn"
        const val SERVICE_ACTION = "de.blinkt.openvpn.api.IOpenVPNAPIService"
        const val DESC = "de.blinkt.openvpn.api.IOpenVPNAPIService"
        const val CB_DESC = "de.blinkt.openvpn.api.IOpenVPNStatusCallback"
        const val CONNECT_TIMEOUT_MS = 30_000L

        val KNOWN_STATES = setOf(
            "CONNECTED", "AUTH_FAILED", "DISCONNECTED", "EXITING", "NOPROCESS", "CONNECTING", "WAIT",
            "AUTH", "GET_CONFIG", "ASSIGN_IP", "ADD_ROUTES", "RECONNECTING", "RESOLVE", "TCP_CONNECT",
            "NONETWORK", "CONNECTRETRY", "VPN_GENERATE_CONFIG",
        )
        val LOST_STATES = setOf("DISCONNECTED", "EXITING", "NOPROCESS")
    }
}

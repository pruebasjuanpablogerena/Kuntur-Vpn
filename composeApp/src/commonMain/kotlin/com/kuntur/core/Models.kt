package com.kuntur.core

/** Configuración OpenVPN ya revisada: sin scripts ni directivas peligrosas. */
data class SafeConfig(val text: String, val dropped: List<String>)

data class VpnServer(
    val id: String,
    val host: String,
    val ip: String,
    val countryCode: String,
    val countryName: String,
    val pingMs: Int,
    val speedMbps: Double,
    val sessions: Int,
    val uptimeDays: Double,
    val totalUsers: Long,
    val logPolicy: String,
    val operator: String,
    val config: SafeConfig,
    /** Última vez (ms) que apareció en la lista de VPN Gate. 0 = desconocido. */
    val lastSeen: Long = 0,
    /** "oficial" (vpngate.net) o "espejo" (copia comunitaria). */
    val source: String = "oficial",
)

data class RankedServer(val server: VpnServer, val score: Double, val reason: String)

data class CountryInfo(val code: String, val name: String, val ranked: List<RankedServer>) {
    val best: RankedServer get() = ranked.first()
}

/** Resultado del último análisis de la lista de servidores. */
data class ScanSummary(
    val accepted: Int,
    val rejected: Int,
    val reasons: Map<String, Int>,
    val at: Long,
)

sealed interface ConnState {
    data object Disconnected : ConnState
    data class Searching(val message: String) : ConnState
    data class Connecting(val server: VpnServer, val attempt: Int, val total: Int) : ConnState
    data class Connected(val server: VpnServer, val since: Long) : ConnState
    data class Failed(val message: String, val needsEngine: Boolean = false) : ConnState
}

sealed interface EngineResult {
    data class Success(val connectMs: Long) : EngineResult
    /** El servidor no respondió: cuenta en el aprendizaje. */
    data class Failure(val reason: String) : EngineResult
    /** No se pudo intentar (falta el motor, permiso denegado...): NO cuenta contra el servidor. */
    data class Unavailable(val reason: String, val needsInstall: Boolean = false) : EngineResult
}

/** Lo que la app le pide al motor además del perfil del servidor. */
data class EngineOptions(val dns: List<String>, val killSwitch: Boolean, val tapDriver: Boolean = false)

interface VpnEngine {
    suspend fun connect(server: VpnServer, options: EngineOptions): EngineResult
    suspend fun disconnect()

    /** Se llama cuando la VPN termina por su cuenta (no cuando la cortas tú). */
    var onLost: (() -> Unit)?

    /** true solo si el túnel está realmente activo. El proxy lo consulta antes de cada conexión. */
    fun isTunnelUp(): Boolean

    /** Últimas líneas técnicas de la conexión, para saber por qué falló. */
    fun diagnostics(): String
}

/** Lo que se muestra en la notificación mientras la VPN está activa. */
data class StatusInfo(val title: String, val text: String, val sharing: Boolean, val canShare: Boolean)

// ---------- compartir internet ----------

data class SharingIface(val label: String, val ip: String, val hotspotLike: Boolean)

data class SharingStats(
    val active: Int = 0,
    val total: Long = 0,
    val blocked: Long = 0,
    val refusedNoVpn: Long = 0,
    val bytesUp: Long = 0,
    val bytesDown: Long = 0,
    val devices: Int = 0,
)

/** Un sitio que el proxy bloqueó recientemente, para poder permitirlo con un toque. */
data class BlockedEntry(val host: String, val reason: String, val count: Int)

interface SharingBackend {
    fun interfaces(): List<SharingIface>

    /** Devuelve null si arrancó bien, o el mensaje de error. */
    fun start(
        ips: List<String>,
        port: Int,
        user: String?,
        pass: String?,
        isBlocked: (String) -> Boolean,
        egressAllowed: () -> Boolean,
        onBlocked: (String) -> Unit,
    ): String?

    fun stop()
    fun isRunning(): Boolean
    fun stats(): SharingStats

    /** Pide la IP pública a través del propio proxy. Devuelve la IP o lanza una excepción con el motivo. */
    fun selfTest(ip: String, port: Int, user: String?, pass: String?): String
}

fun countryFlag(code: String): String {
    if (code.length != 2) return ""
    fun cp(c: Char): String {
        val v = (0x1F1E6 + (c.uppercaseChar() - 'A')) - 0x10000
        return charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
    }
    return cp(code[0]) + cp(code[1])
}

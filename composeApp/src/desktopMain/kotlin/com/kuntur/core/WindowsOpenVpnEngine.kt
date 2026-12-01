package com.kuntur.core

import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.Shell32
import com.sun.jna.platform.win32.ShellAPI
import com.sun.jna.ptr.IntByReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/** SEE_MASK_NOCLOSEPROCESS de la API de Windows: pide el identificador del proceso para poder esperarlo. */
private const val SEE_MASK_NOCLOSEPROCESS = 0x00000040

/**
 * Estado que reporta la interfaz de gestión de OpenVPN.
 * En tiempo real: ">STATE:hora,CONNECTED,SUCCESS,..."; en el historial: "hora,CONNECTED,SUCCESS,...".
 */
internal fun parseStateLine(line: String): String? {
    val body = when {
        line.startsWith(">STATE:") -> line.removePrefix(">STATE:")
        Regex("^\\d{9,},[A-Z_]+,").containsMatchIn(line) -> line
        else -> return null
    }
    return body.split(',').getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * Motor para Windows: usa el OpenVPN oficial. Si no está instalado, Kuntur instala el que trae
 * incluido (instalador firmado por OpenVPN) pidiendo permiso de administrador una vez.
 *
 * - Se inicia con el permiso estándar de Windows (ShellExecute "runas"), sin PowerShell oculto.
 * - Se controla por la interfaz de gestión de OpenVPN, solo en 127.0.0.1, con contraseña aleatoria.
 * - Todo lo que OpenVPN escribe se guarda en un registro para poder ver por qué falló.
 */
internal class WindowsOpenVpnEngine : VpnEngine {

    override var onLost: (() -> Unit)? = null

    @Volatile private var connectedFlag = false
    @Volatile private var socket: Socket? = null
    @Volatile private var workDir: File? = null
    @Volatile private var logFile: File? = null
    @Volatile private var lastLog = ""
    @Volatile private var generation = 0
    private val notes = ArrayDeque<String>()

    override fun isTunnelUp(): Boolean = connectedFlag

    // ------------------------------------------------------------ diagnóstico

    private fun note(line: String) = synchronized(notes) {
        notes.addLast(line)
        while (notes.size > 30) notes.removeFirst()
    }

    private fun logTail(): String {
        val f = logFile
        val text = try { if (f != null && f.isFile) f.readLines().takeLast(30).joinToString("\n") else "" } catch (_: Exception) { "" }
        return text.ifBlank { lastLog }
    }

    override fun diagnostics(): String {
        val mine = synchronized(notes) { notes.joinToString("\n") }
        val log = logTail()
        return if (log.isBlank()) mine else "$mine\n--- registro de OpenVPN ---\n$log"
    }

    /** Última línea del registro que parece un error, para mostrarla en el mensaje de fallo. */
    private fun lastErrorLine(): String {
        val line = logTail().lines().lastOrNull {
            val l = it.lowercase()
            "error" in l || "fail" in l || "refused" in l || "cannot" in l || "unable" in l
        } ?: return ""
        return " — " + line.trim().take(140)
    }

    // ------------------------------------------------------------ localizar / instalar

    private fun findOpenVpn(): File? {
        val roots = listOfNotNull(System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)"), "C:\\Program Files")
        for (r in roots) {
            val f = File(r, "OpenVPN\\bin\\openvpn.exe")
            if (f.isFile) return f
        }
        return null
    }

    private fun bundledMsi(): File? =
        System.getProperty("compose.application.resources.dir")?.let { File(it, "OpenVPN.msi") }?.takeIf { it.isFile }

    /** null si el archivo tiene firma digital válida de OpenVPN; si no, el motivo. */
    private fun verifySignature(file: File): String? = try {
        val path = file.absolutePath.replace("'", "''")
        val script = "\$s = Get-AuthenticodeSignature -LiteralPath '$path'; " +
            "Write-Output (\$s.Status.ToString() + '|' + \$s.SignerCertificate.Subject)"
        val p = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)
            .redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        p.waitFor()
        val line = out.lines().lastOrNull().orEmpty()
        if (line.startsWith("Valid|") && line.contains("OpenVPN", ignoreCase = true)) null
        else "Windows no reconoce la firma digital de ${file.name} (${line.take(60)}). Por seguridad no se ejecuta."
    } catch (e: Exception) {
        "No se pudo comprobar la firma de ${file.name} (${e.message}). Por seguridad no se ejecuta."
    }

    /** Ejecuta un programa con permisos de administrador (aviso estándar de Windows). -1 = el usuario no lo permitió. */
    private fun runElevated(file: String, params: String, wait: Boolean, timeoutMs: Int = 0): Int {
        val info = ShellAPI.SHELLEXECUTEINFO()
        info.cbSize = info.size()
        info.fMask = SEE_MASK_NOCLOSEPROCESS
        info.lpVerb = "runas"
        info.lpFile = file
        info.lpParameters = params
        info.nShow = 0 // SW_HIDE
        if (!Shell32.INSTANCE.ShellExecuteEx(info)) return -1
        val h = info.hProcess ?: return 0
        return try {
            if (!wait) {
                0
            } else {
                Kernel32.INSTANCE.WaitForSingleObject(h, timeoutMs)
                val code = IntByReference()
                Kernel32.INSTANCE.GetExitCodeProcess(h, code)
                code.value
            }
        } finally {
            Kernel32.INSTANCE.CloseHandle(h)
        }
    }

    /** Instala el OpenVPN incluido. null = bien; si no, el motivo. */
    private suspend fun installBundled(): String? {
        val msi = bundledMsi() ?: return "no viene incluido en esta instalación de Kuntur"
        val bad = withContext(Dispatchers.IO) { verifySignature(msi) }
        if (bad != null) return bad
        note("Instalando OpenVPN (se hace una sola vez)…")
        val sys = System.getenv("SystemRoot") ?: "C:\\Windows"
        val code = withContext(Dispatchers.IO) {
            runElevated("$sys\\System32\\msiexec.exe", "/i \"${msi.absolutePath}\" /qn /norestart", wait = true, timeoutMs = 300_000)
        }
        note("El instalador terminó con el código $code")
        return when (code) {
            0, 3010 -> null
            -1 -> "no diste el permiso de administrador"
            else -> "el instalador de OpenVPN terminó con el código $code"
        }
    }

    // ------------------------------------------------------------ VpnEngine

    override suspend fun connect(server: VpnServer, options: EngineOptions): EngineResult {
        if (!System.getProperty("os.name").orEmpty().lowercase().contains("windows")) {
            return EngineResult.Unavailable("El motor de conexión de escritorio solo está disponible en Windows por ahora.")
        }
        var found = findOpenVpn()
        if (found == null) {
            val err = installBundled()
            found = findOpenVpn()
            if (found == null) {
                return EngineResult.Unavailable(
                    "Falta OpenVPN, el componente que crea la VPN en Windows" + (if (err != null) " ($err)" else "") +
                        ". Instálalo desde openvpn.net con las opciones por defecto y vuelve a pulsar Conectar.",
                    needsInstall = true,
                )
            }
        }
        val exe: File = found
        // Se ejecuta como administrador: antes se comprueba que sea el OpenVPN oficial y firmado.
        val bad = withContext(Dispatchers.IO) { verifySignature(exe) }
        if (bad != null) return EngineResult.Unavailable(bad)

        disconnect()
        synchronized(notes) { notes.clear() }
        lastLog = ""
        val myGen = ++generation
        val dir = withContext(Dispatchers.IO) { java.nio.file.Files.createTempDirectory("kuntur").toFile() }
        workDir = dir
        val logPath = File(dir, "openvpn.log")
        logFile = logPath
        val password = secureRandomString(24)
        val port = withContext(Dispatchers.IO) {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        }
        val deferred = CompletableDeferred<EngineResult>()
        val t0 = System.currentTimeMillis()
        note("Servidor ${server.host} (${server.countryName}), OpenVPN en ${exe.absolutePath}")

        try {
            val extra = buildList {
                add("allow-compression yes")          // los servidores públicos antiguos usan compresión
                add("tls-cert-profile insecure")      // certificados autofirmados y antiguos de servidores voluntarios
                if (options.killSwitch) add("block-outside-dns")
                if (options.tapDriver) add("windows-driver tap-windows6") // así Windows lo ofrece para compartir la conexión
            }
            withContext(Dispatchers.IO) {
                File(dir, "profile.ovpn").writeText(ConfigBuilder.build(server.config, options.dns, extra))
                File(dir, "mgmt.pw").writeText(password)
            }
            val params = listOf(
                "--config", File(dir, "profile.ovpn").absolutePath,
                "--management", "127.0.0.1", port.toString(), File(dir, "mgmt.pw").absolutePath,
                "--log", logPath.absolutePath,
                "--verb", "3",
            ).joinToString(" ") { if (it.contains(' ')) "\"$it\"" else it }

            val code = withContext(Dispatchers.IO) { runElevated(exe.absolutePath, params, wait = false) }
            if (code != 0) {
                cleanup()
                return EngineResult.Unavailable("Windows no dio permiso de administrador para iniciar OpenVPN.")
            }
            note("OpenVPN iniciado; esperando su interfaz de control…")

            val s = withTimeoutOrNull(45_000) { waitForManagement(port) }
            if (s == null) {
                val extraInfo = lastErrorLine()
                cleanup()
                return EngineResult.Failure("OpenVPN no arrancó$extraInfo")
            }
            socket = s
            val reader = Thread { readLoop(s, password, deferred, myGen) }
            reader.isDaemon = true
            reader.start()
        } catch (e: Exception) {
            cleanup()
            return EngineResult.Failure("no se pudo iniciar (${e.message})")
        }

        val r = withTimeoutOrNull(35_000) { deferred.await() }
        return when (r) {
            is EngineResult.Success -> {
                connectedFlag = true
                note("Conectado en ${(System.currentTimeMillis() - t0) / 1000} s")
                EngineResult.Success(System.currentTimeMillis() - t0)
            }
            null -> {
                val why = lastErrorLine()
                disconnect()
                EngineResult.Failure("sin respuesta en 35 s$why")
            }
            is EngineResult.Failure -> {
                val why = lastErrorLine()
                disconnect()
                EngineResult.Failure(r.reason + why)
            }
            else -> {
                disconnect()
                r
            }
        }
    }

    private suspend fun waitForManagement(port: Int): Socket? {
        while (true) {
            try {
                val s = Socket()
                s.connect(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 500)
                return s
            } catch (_: Exception) {
                delay(500)
            }
        }
    }

    private fun readLoop(s: Socket, password: String, deferred: CompletableDeferred<EngineResult>, gen: Int) {
        try {
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.ISO_8859_1))
            val out = s.getOutputStream()
            fun send(t: String) { out.write((t + "\n").toByteArray()); out.flush() }
            val sb = StringBuilder()
            while (true) {
                val c = reader.read()
                if (c < 0) break
                if (c == '\n'.code) {
                    handleLine(sb.toString().trim(), deferred, gen, ::send)
                    sb.setLength(0)
                } else {
                    sb.append(c.toChar())
                    if (sb.endsWith("ENTER PASSWORD:")) {
                        send(password)
                        sb.setLength(0)
                    }
                }
            }
        } catch (_: Exception) {
        }
        // Se cerró la gestión: OpenVPN terminó
        if (gen == generation) {
            val was = connectedFlag
            connectedFlag = false
            deferred.complete(EngineResult.Failure("OpenVPN terminó"))
            if (was) onLost?.invoke()
            cleanup()
        }
    }

    private fun handleLine(line: String, deferred: CompletableDeferred<EngineResult>, gen: Int, send: (String) -> Unit) {
        if (gen != generation) return
        when {
            line.startsWith("SUCCESS: password is correct") -> send("state on all")
            line.startsWith(">PASSWORD:Need 'Auth'") -> {
                // Servidores públicos de VPN Gate: usuario y clave "vpn"
                send("username \"Auth\" vpn")
                send("password \"Auth\" vpn")
            }
            else -> {
                val st = parseStateLine(line)
                if (st != null) note("Estado: $st")
                when (st) {
                    "CONNECTED" -> deferred.complete(EngineResult.Success(0))
                    "AUTH_FAILED" -> deferred.complete(EngineResult.Failure("autenticación rechazada"))
                    "EXITING" -> deferred.complete(EngineResult.Failure("OpenVPN terminó"))
                    else -> {}
                }
            }
        }
    }

    override suspend fun disconnect() {
        connectedFlag = false
        generation++
        val s = socket
        socket = null
        if (s != null) {
            withContext(Dispatchers.IO) {
                try {
                    s.getOutputStream().apply { write("signal SIGTERM\n".toByteArray()); flush() }
                    Thread.sleep(400)
                } catch (_: Exception) {
                }
                try { s.close() } catch (_: Exception) { }
            }
        }
        cleanup()
    }

    /** Borra los archivos temporales, guardando antes el registro para poder mostrarlo. */
    private fun cleanup() {
        val d = workDir ?: return
        workDir = null
        lastLog = try { logFile?.takeIf { it.isFile }?.readLines()?.takeLast(30)?.joinToString("\n") ?: lastLog } catch (_: Exception) { lastLog }
        try { d.deleteRecursively() } catch (_: Exception) { }
    }
}

package com.kuntur.core

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties

private class FileStorage : KeyValueStorage {
    private val file = File(System.getProperty("user.home"), ".kuntur/settings.properties")
    private val props = Properties()

    init {
        try {
            if (file.exists()) file.inputStream().use { props.load(it) }
        } catch (_: Exception) {
        }
    }

    override fun getString(key: String): String? = props.getProperty(key)

    @Synchronized
    override fun putString(key: String, value: String) {
        props.setProperty(key, value)
        try {
            file.parentFile.mkdirs()
            file.outputStream().use { props.store(it, null) }
        } catch (_: Exception) {
        }
    }
}

actual fun createStorage(): KeyValueStorage = FileStorage()

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

actual fun formatClock(millis: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(millis))

actual fun secureRandomString(length: Int): String {
    val chars = "abcdefghjkmnpqrstuvwxyz23456789"
    val r = java.security.SecureRandom()
    return (1..length).map { chars[r.nextInt(chars.length)] }.joinToString("")
}

actual fun createVpnEngine(): VpnEngine = WindowsOpenVpnEngine()

actual fun createSharingBackend(): SharingBackend = DesktopSharingBackend()

actual fun platformName(): String = "Windows"

actual fun openEngineInstallPage(): Boolean = try {
    java.awt.Desktop.getDesktop().browse(java.net.URI("https://openvpn.net/community-downloads/"))
    true
} catch (_: Exception) {
    false
}

/** En Windows, el bloqueo de DNS fuera del túnel se activa en el perfil (block-outside-dns). */
actual fun openKillSwitchSettings(): Boolean = false

actual fun openHotspotSettings(): Boolean = try {
    java.awt.Desktop.getDesktop().browse(java.net.URI("ms-settings:network-mobilehotspot"))
    true
} catch (_: Exception) {
    false
}

private fun appFile(name: String): java.io.File = java.io.File(System.getProperty("user.home"), ".kuntur/$name")

actual fun readTextFile(name: String): String? = try {
    val f = appFile(name)
    if (f.isFile) f.readText() else null
} catch (_: Exception) {
    null
}

actual fun writeTextFile(name: String, text: String) {
    try {
        val f = appFile(name)
        f.parentFile.mkdirs()
        f.writeText(text)
    } catch (_: Exception) {
    }
}

/** En escritorio no hay notificación permanente. */
actual fun showStatus(info: StatusInfo?) {}

actual fun exportTextFile(name: String, text: String): String? = try {
    val dir = java.io.File(System.getProperty("user.home"), "Downloads")
    dir.mkdirs()
    java.io.File(dir, name).writeText(text)
    "Descargas\\$name"
} catch (_: Exception) {
    null
}

actual fun openNetworkConnections(): Boolean = try {
    ProcessBuilder("control.exe", "ncpa.cpl").start()
    true
} catch (_: Exception) {
    false
}

actual fun wifiHostingInfo(): String = try {
    val p = ProcessBuilder("netsh", "wlan", "show", "drivers").redirectErrorStream(true).start()
    val text = p.inputStream.bufferedReader(Charsets.ISO_8859_1).readText()
    p.waitFor()
    val line = text.lines().firstOrNull { val l = it.lowercase(); "hospedad" in l || "hosted" in l }
    val value = line?.substringAfter(':', "")?.trim().orEmpty()
    when {
        line == null -> "No se pudo comprobar: este PC no parece tener Wi-Fi o Windows no respondió."
        value.startsWith("n", ignoreCase = true) ->
            "Tu Wi-Fi NO admite «red hospedada». Prueba igual la «Zona Wi-Fi móvil» de Windows; si no funciona, usa un cable de red."
        else -> "Tu Wi-Fi SÍ admite «red hospedada»: se puede repartir la VPN por Wi-Fi."
    }
} catch (_: Exception) {
    "No se pudo comprobar (¿tiene Wi-Fi este PC?)."
}

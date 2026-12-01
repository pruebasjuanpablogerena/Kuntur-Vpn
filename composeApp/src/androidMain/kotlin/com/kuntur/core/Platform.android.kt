package com.kuntur.core

import android.content.Context
import com.kuntur.AppContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private class PrefsStorage(ctx: Context) : KeyValueStorage {
    private val prefs = ctx.getSharedPreferences("kuntur", Context.MODE_PRIVATE)
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }
}

actual fun createStorage(): KeyValueStorage = PrefsStorage(AppContext.app)

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

actual fun formatClock(millis: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(millis))

actual fun secureRandomString(length: Int): String {
    val chars = "abcdefghjkmnpqrstuvwxyz23456789"
    val r = java.security.SecureRandom()
    return (1..length).map { chars[r.nextInt(chars.length)] }.joinToString("")
}

actual fun createVpnEngine(): VpnEngine = OpenVpnApiEngine()

actual fun createSharingBackend(): SharingBackend = AndroidSharingBackend()

actual fun platformName(): String = "Android"

actual fun openEngineInstallPage(): Boolean {
    val ctx = AppContext.app
    val market = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=de.blinkt.openvpn"))
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    val web = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://f-droid.org/packages/de.blinkt.openvpn/"))
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        ctx.startActivity(market); true
    } catch (_: Exception) {
        try { ctx.startActivity(web); true } catch (_: Exception) { false }
    }
}

actual fun openKillSwitchSettings(): Boolean = try {
    AppContext.app.startActivity(
        android.content.Intent(android.provider.Settings.ACTION_VPN_SETTINGS)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
} catch (_: Exception) {
    false
}

actual fun openHotspotSettings(): Boolean {
    val ctx = AppContext.app
    val tether = android.content.Intent(android.content.Intent.ACTION_MAIN)
        .setClassName("com.android.settings", "com.android.settings.TetherSettings")
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    val generic = android.content.Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS)
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        ctx.startActivity(tether); true
    } catch (_: Exception) {
        try { ctx.startActivity(generic); true } catch (_: Exception) { false }
    }
}

actual fun readTextFile(name: String): String? = try {
    val f = java.io.File(AppContext.app.filesDir, name)
    if (f.isFile) f.readText() else null
} catch (_: Exception) {
    null
}

actual fun writeTextFile(name: String, text: String) {
    try {
        val f = java.io.File(AppContext.app.filesDir, name)
        val tmp = java.io.File(AppContext.app.filesDir, "$name.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) { f.writeText(text); tmp.delete() }
    } catch (_: Exception) {
    }
}

actual fun showStatus(info: StatusInfo?) {
    val ctx = AppContext.app
    try {
        if (info == null) {
            ctx.stopService(android.content.Intent(ctx, com.kuntur.KunturService::class.java))
        } else {
            val i = android.content.Intent(ctx, com.kuntur.KunturService::class.java)
                .setAction(com.kuntur.KunturService.ACTION_SHOW)
                .putExtra(com.kuntur.KunturService.EXTRA_TITLE, info.title)
                .putExtra(com.kuntur.KunturService.EXTRA_TEXT, info.text)
                .putExtra(com.kuntur.KunturService.EXTRA_SHARING, info.sharing)
                .putExtra(com.kuntur.KunturService.EXTRA_CAN_SHARE, info.canShare)
            ctx.startForegroundService(i)
        }
    } catch (_: Exception) {
        // Android puede negar iniciar un servicio en segundo plano; no es grave
    }
    try {
        android.service.quicksettings.TileService.requestListeningState(
            ctx, android.content.ComponentName(ctx, com.kuntur.KunturTileService::class.java)
        )
    } catch (_: Exception) {
    }
}

actual fun exportTextFile(name: String, text: String): String? = try {
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
            put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/x-openvpn-profile")
            put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
        }
        val resolver = AppContext.app.contentResolver
        val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        if (uri == null) {
            null
        } else {
            resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            "Descargas/$name"
        }
    } else {
        null
    }
} catch (_: Exception) {
    null
}

actual fun openNetworkConnections(): Boolean = false

actual fun wifiHostingInfo(): String = "Esta comprobación es solo para Windows."

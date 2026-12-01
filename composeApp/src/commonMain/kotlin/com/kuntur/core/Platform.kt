package com.kuntur.core

/** Almacenamiento simple clave/valor (SharedPreferences en Android, archivo en Windows). */
interface KeyValueStorage {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
}

expect fun createStorage(): KeyValueStorage
expect fun currentTimeMillis(): Long
expect fun formatClock(millis: Long): String

/** Motor VPN de la plataforma: OpenVPN para Android (vía su API) o OpenVPN instalado en Windows. */
expect fun createVpnEngine(): VpnEngine

/** Servidor proxy para compartir la salida de la VPN. */
expect fun createSharingBackend(): SharingBackend

/** Abre la página para instalar el motor. Devuelve false si no pudo. */
expect fun openEngineInstallPage(): Boolean

/** Abre los ajustes de VPN del sistema (kill switch en Android). false si no aplica. */
expect fun openKillSwitchSettings(): Boolean

/** "Android" o "Windows". */
expect fun platformName(): String

/** Texto aleatorio criptográficamente seguro (letras y números sin ambigüedades). */
expect fun secureRandomString(length: Int): String

/** Abre los ajustes de zona Wi-Fi / punto de acceso del sistema. false si no pudo. */
expect fun openHotspotSettings(): Boolean

/** Archivos privados de la app (caché de servidores). */
expect fun readTextFile(name: String): String?
expect fun writeTextFile(name: String, text: String)

/** Muestra u oculta la notificación de estado (Android). null = ocultar. */
expect fun showStatus(info: StatusInfo?)

/** Guarda un archivo de texto donde el usuario pueda encontrarlo (Descargas). Devuelve dónde quedó, o null si falló. */
expect fun exportTextFile(name: String, text: String): String?

/** Abre "Conexiones de red" de Windows (para compartir la VPN con un cable). false si no aplica. */
expect fun openNetworkConnections(): Boolean

/** Windows: dice si el Wi-Fi del PC admite "red hospedada" (necesaria para repartir la VPN por Wi-Fi). */
expect fun wifiHostingInfo(): String

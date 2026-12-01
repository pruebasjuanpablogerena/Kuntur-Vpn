package com.kuntur.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kuntur.core.dns.Blocklists
import com.kuntur.core.dns.DnsUpstream

/** Interruptores de protección y comportamiento. Se guardan al cambiar. */
class Settings(private val storage: KeyValueStorage) {

    private fun flag(key: String, default: Boolean): Boolean =
        storage.getString(key)?.let { it == "1" } ?: default

    private fun save(key: String, v: Boolean) = storage.putString(key, if (v) "1" else "0")

    var blockAds by mutableStateOf(flag("blockAds", true)); private set
    var securityDns by mutableStateOf(flag("securityDns", true)); private set
    var suspiciousDomains by mutableStateOf(flag("suspicious", true)); private set
    var killSwitch by mutableStateOf(flag("killSwitch", true)); private set
    var autoFailover by mutableStateOf(flag("failover", true)); private set
    var smartLearning by mutableStateOf(flag("learning", true)); private set
    var openWifiAlert by mutableStateOf(flag("openWifi", true)); private set

    var dnsUpstream by mutableStateOf(
        DnsUpstream.entries.firstOrNull { it.name == storage.getString("dns") } ?: DnsUpstream.ADGUARD
    ); private set

    /** Países favoritos (códigos de 2 letras). */
    var favorites by mutableStateOf(
        storage.getString("favorites")?.split(',')?.filter { it.length == 2 }?.toSet() ?: emptySet()
    ); private set

    /** Último país elegido; null = el más rápido. */
    var lastCountry by mutableStateOf(storage.getString("lastCountry")?.takeIf { it.length == 2 }); private set

    // ---- automático ----
    var autoReconnect by mutableStateOf(flag("autoReconnect", true)); private set
    var autoConnectOnStart by mutableStateOf(flag("autoStart", false)); private set
    var leakCheck by mutableStateOf(flag("leakCheck", true)); private set

    /** Suma servidores de copias públicas de VPN Gate (GitHub). */
    var useMirrors by mutableStateOf(flag("useMirrors", true)); private set

    /** Al conectar, vuelve a pedir la lista desde ese país: VPN Gate muestra una parte distinta. */
    var discoverOnConnect by mutableStateOf(flag("discover", true)); private set
    var lastMirrorFetch by mutableStateOf(storage.getString("lastMirror")?.toLongOrNull() ?: 0L); private set

    fun updateUseMirrors(v: Boolean) { useMirrors = v; save("useMirrors", v) }
    fun updateDiscoverOnConnect(v: Boolean) { discoverOnConnect = v; save("discover", v) }
    fun updateLastMirrorFetch(t: Long) { lastMirrorFetch = t; storage.putString("lastMirror", t.toString()) }

    /**
     * Windows: usa el controlador TAP en vez de Wintun. Windows solo deja elegir como fuente de la "Zona Wi-Fi móvil"
     * (o de Compartir conexión) los adaptadores tipo TAP, que es lo que permite darle la VPN a un TV Box.
     */
    var tvBoxMode by mutableStateOf(flag("tvBox", false)); private set

    fun updateTvBoxMode(v: Boolean) { tvBoxMode = v; save("tvBox", v) }

    fun updateAutoReconnect(v: Boolean) { autoReconnect = v; save("autoReconnect", v) }
    fun updateAutoConnectOnStart(v: Boolean) { autoConnectOnStart = v; save("autoStart", v) }
    fun updateLeakCheck(v: Boolean) { leakCheck = v; save("leakCheck", v) }

    /** Minutos tras los cuales se deja de compartir solo (0 = nunca). */
    var shareTimeoutMin by mutableStateOf(
        storage.getString("shareTimeout")?.toIntOrNull()?.takeIf { it == 0 || it == 30 || it == 60 || it == 120 } ?: 0
    ); private set

    fun updateShareTimeout(v: Int) { shareTimeoutMin = v; storage.putString("shareTimeout", v.toString()) }

    /** Sitios que el usuario decidió permitir aunque la lista o la heurística los bloqueen. */
    var allowedHosts by mutableStateOf(
        storage.getString("allowed")?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet<String>()
    ); private set

    fun addAllowed(host: String) {
        val h = host.lowercase().trim()
        if (Regex("^[a-z0-9.-]{1,253}$").matches(h)) {
            allowedHosts = allowedHosts + h
            storage.putString("allowed", allowedHosts.joinToString(","))
        }
    }

    // ---- compartir internet ----
    var sharePort by mutableStateOf(storage.getString("sharePort")?.toIntOrNull()?.takeIf { it in 1024..65535 } ?: 8080); private set
    var shareAuth by mutableStateOf(flag("shareAuth", false)); private set

    /** Contraseña del proxy: se genera una vez, aleatoria. */
    val sharePassword: String = storage.getString("sharePass")?.takeIf { it.length >= 8 } ?: run {
        val p = secureRandomString(12)
        storage.putString("sharePass", p)
        p
    }

    fun updateSharePort(v: Int) { if (v in 1024..65535) { sharePort = v; storage.putString("sharePort", v.toString()) } }
    fun updateShareAuth(v: Boolean) { shareAuth = v; save("shareAuth", v) }

    fun toggleFavorite(code: String) {
        favorites = if (code in favorites) favorites - code else favorites + code
        storage.putString("favorites", favorites.joinToString(","))
    }

    fun updateLastCountry(code: String?) {
        lastCountry = code
        storage.putString("lastCountry", code ?: "")
    }

    private val groups = mutableStateMapOf<String, Boolean>().also { m ->
        for (g in Blocklists.GROUPS) m[g.id] = flag("g_" + g.id, g.defaultOn)
    }

    fun updateBlockAds(v: Boolean) { blockAds = v; save("blockAds", v) }
    fun updateSecurityDns(v: Boolean) { securityDns = v; save("securityDns", v) }
    fun updateSuspicious(v: Boolean) { suspiciousDomains = v; save("suspicious", v) }
    fun updateKillSwitch(v: Boolean) { killSwitch = v; save("killSwitch", v) }
    fun updateAutoFailover(v: Boolean) { autoFailover = v; save("failover", v) }
    fun updateSmartLearning(v: Boolean) { smartLearning = v; save("learning", v) }
    fun updateOpenWifiAlert(v: Boolean) { openWifiAlert = v; save("openWifi", v) }
    fun updateDns(v: DnsUpstream) { dnsUpstream = v; storage.putString("dns", v.name) }

    fun groupOn(id: String): Boolean = groups[id] ?: false
    fun setGroup(id: String, v: Boolean) { groups[id] = v; save("g_$id", v) }

    fun enabledDomains(): Set<String> {
        if (!blockAds) return emptySet()
        val s = HashSet<String>()
        for (g in Blocklists.GROUPS) if (groupOn(g.id)) s.addAll(g.domains)
        return s
    }

    /** Cuántos interruptores de protección están activos (de 4). */
    fun activeProtections(): Int =
        listOf(blockAds, securityDns, suspiciousDomains, killSwitch).count { it }
}

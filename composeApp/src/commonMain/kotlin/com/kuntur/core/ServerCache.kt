package com.kuntur.core

import com.kuntur.core.vpngate.ConfigSanitizer
import com.kuntur.core.vpngate.SanitizeResult
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Memoria de servidores. VPN Gate entrega una lista distinta cada vez; sin esto, un país
 * (por ejemplo Estados Unidos) podía aparecer una vez y desaparecer en la siguiente descarga.
 * Los servidores se recuerdan 3 días y los que ya no salen bajan en el ranking.
 */
object ServerCache {
    const val FILE = "servers.tsv"
    private const val KEEP_MS = 7L * 24 * 60 * 60 * 1000
    private const val PER_COUNTRY = 30
    private const val MAX = 2400

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    @OptIn(ExperimentalEncodingApi::class)
    fun encode(servers: List<VpnServer>): String = servers.joinToString("\n") { s ->
        listOf(
            s.ip, clean(s.host), s.countryCode, clean(s.countryName), s.pingMs.toString(), s.speedMbps.toString(),
            s.sessions.toString(), s.uptimeDays.toString(), s.totalUsers.toString(), clean(s.logPolicy),
            clean(s.operator), s.lastSeen.toString(), Base64.encode(s.config.text.encodeToByteArray()), clean(s.source),
        ).joinToString("\t")
    }

    /** Lee la caché y vuelve a revisar cada perfil: un archivo manipulado no se salta la seguridad. */
    @OptIn(ExperimentalEncodingApi::class)
    fun decode(text: String): List<VpnServer> {
        val out = ArrayList<VpnServer>()
        for (line in text.lineSequence()) {
            val p = line.split('\t')
            if (p.size < 13) continue
            val raw = try { Base64.decode(p[12]).decodeToString() } catch (e: Exception) { continue }
            val cfg = (ConfigSanitizer.sanitize(raw) as? SanitizeResult.Ok)?.config ?: continue
            out += VpnServer(
                id = p[0], host = p[1], ip = p[0], countryCode = p[2], countryName = p[3],
                pingMs = p[4].toIntOrNull() ?: 999, speedMbps = p[5].toDoubleOrNull() ?: 0.0,
                sessions = p[6].toIntOrNull() ?: 0, uptimeDays = p[7].toDoubleOrNull() ?: 0.0,
                totalUsers = p[8].toLongOrNull() ?: 0, logPolicy = p[9], operator = p[10],
                config = cfg, lastSeen = p[11].toLongOrNull() ?: 0, source = p.getOrNull(13)?.ifBlank { null } ?: "oficial",
            )
        }
        return out
    }

    /** Los nuevos reemplazan a los viejos; los viejos que siguen siendo recientes se conservan. */
    fun merge(fresh: List<VpnServer>, cached: List<VpnServer>, now: Long): List<VpnServer> {
        val stamped = fresh.map { it.copy(lastSeen = now) }
        val ids = stamped.mapTo(HashSet()) { it.id }
        val kept = cached.filter { it.id !in ids && it.lastSeen > 0 && now - it.lastSeen < KEEP_MS }
        // Tope por país: así un país con cientos de servidores no desplaza a los demás
        return (stamped + kept).distinctBy { it.id }
            .groupBy { it.countryCode }
            .flatMap { (_, list) ->
                list.sortedWith(
                    compareBy<VpnServer> { if (it.source == "oficial") 0 else 1 }
                        .thenByDescending { it.lastSeen }
                        .thenByDescending { it.speedMbps }
                ).take(PER_COUNTRY)
            }
            .sortedByDescending { it.lastSeen }
            .take(MAX)
    }
}

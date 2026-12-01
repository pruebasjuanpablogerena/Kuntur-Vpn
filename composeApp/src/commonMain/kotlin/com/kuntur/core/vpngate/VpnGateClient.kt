package com.kuntur.core.vpngate

import com.kuntur.core.SpanishNames
import com.kuntur.core.VpnServer
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

data class FetchResult(
    val servers: List<VpnServer>,
    val rejected: Int,
    val reasons: Map<String, Int>,
)

/** De dónde sale la lista. Todas entregan el mismo formato CSV de VPN Gate. */
object ServerSources {
    const val OFFICIAL = "https://www.vpngate.net/api/iphone/"

    /**
     * Copias públicas de la lista de VPN Gate que mantiene la comunidad (HTTPS). Suman servidores porque VPN Gate
     * muestra una lista parcial distinta según desde dónde se le pregunte. No son la fuente oficial.
     */
    val MIRRORS = listOf(
        "https://cdn.jsdelivr.net/gh/GeorgeXie2333/vpngate-list-mirror@latest/data/vpngate.csv",
        "https://raw.githubusercontent.com/thihabobo/vpngate-cache/main/servers.csv",
        "https://raw.githubusercontent.com/kaydream/vpngate-mirror/main/servers.csv",
        "https://raw.githubusercontent.com/AbolDev/vpngate-mirror/main/vpngate.csv",
    )
}

/** Cliente de la lista pública de VPN Gate (solo HTTPS). */
class VpnGateClient(
    private val http: HttpClient = HttpClient { install(HttpTimeout) { requestTimeoutMillis = 45_000; connectTimeoutMillis = 15_000 } },
) {
    suspend fun fetchServers(): FetchResult = fetch(ServerSources.OFFICIAL, "oficial")

    /** Descarga una lista (oficial o espejo) y revisa cada perfil. [source] queda anotado en cada servidor. */
    suspend fun fetch(url: String, source: String): FetchResult {
        require(url.startsWith("https://")) { "Solo HTTPS" }
        val body = http.get(url) { timeout { requestTimeoutMillis = 120_000 } }.bodyAsText()
        if (body.length > 40_000_000) throw IllegalStateException("Respuesta demasiado grande")
        // La revisión de miles de perfiles se hace fuera del hilo de la pantalla
        return withContext(Dispatchers.Default) { parse(body, source) }
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun parse(csv: String, source: String = "oficial"): FetchResult {
        val servers = mutableListOf<VpnServer>()
        val reasons = HashMap<String, Int>()
        var rejected = 0
        val ipv4 = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")
        val cc = Regex("^[A-Za-z]{2}$")

        for (line in csv.lineSequence()) {
            if (line.isBlank() || line.startsWith("*") || line.startsWith("#")) continue
            val p = line.split(',')
            if (p.size < 15) continue
            val ip = p[1].trim()
            val code = p[6].trim().uppercase()
            if (!ipv4.matches(ip) || !cc.matches(code)) continue

            val raw = try {
                Base64.decode(p.last().trim().filter { !it.isWhitespace() }).decodeToString()
            } catch (e: Exception) {
                rejected++; reasons["perfil ilegible"] = (reasons["perfil ilegible"] ?: 0) + 1; continue
            }
            when (val r = ConfigSanitizer.sanitize(raw)) {
                is SanitizeResult.Rejected -> { rejected++; reasons[r.reason] = (reasons[r.reason] ?: 0) + 1 }
                is SanitizeResult.Ok -> servers += VpnServer(
                    id = ip,
                    host = p[0].trim(),
                    ip = ip,
                    countryCode = code,
                    countryName = SpanishNames.of(code) ?: p[5].trim(),
                    pingMs = p[3].trim().toIntOrNull() ?: 999,
                    speedMbps = (p[4].trim().toLongOrNull() ?: 0L) / 1_000_000.0,
                    sessions = p[7].trim().toIntOrNull() ?: 0,
                    uptimeDays = (p[8].trim().toLongOrNull() ?: 0L) / 86_400_000.0,
                    totalUsers = p[9].trim().toLongOrNull() ?: 0L,
                    logPolicy = p[11].trim().ifBlank { "desconocido" },
                    operator = p[12].trim(),
                    config = r.config,
                    source = source,
                )
            }
        }
        return FetchResult(servers, rejected, reasons)
    }
}

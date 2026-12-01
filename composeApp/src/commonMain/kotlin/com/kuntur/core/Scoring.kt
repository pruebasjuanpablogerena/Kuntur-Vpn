package com.kuntur.core

import kotlin.math.ln
import kotlin.math.min

object ServerScorer {
    private const val COOLDOWN_MS = 10 * 60 * 1000L
    private const val STALE_MS = 3 * 60 * 60 * 1000L

    fun rank(servers: List<VpnServer>, store: LearningStore, now: Long): List<RankedServer> =
        servers.map { score(it, store.statsFor(it.id), now) }.sortedByDescending { it.score }

    fun score(s: VpnServer, st: ServerStats, now: Long): RankedServer {
        val speedN = min(1.0, ln(1 + s.speedMbps) / ln(101.0))
        val learnedN = if (st.ewmaMbps > 0) min(1.0, ln(1 + st.ewmaMbps) / ln(101.0)) else speedN
        val speed = 0.5 * speedN + 0.5 * learnedN
        val pingN = 1.0 - min(s.pingMs, 600) / 600.0
        val uptimeN = min(s.uptimeDays, 30.0) / 30.0
        val loadN = 1.0 - min(s.sessions, 300) / 300.0
        val trust = (st.successes + 1.0) / (st.successes + st.failures + 2.0)
        val recentFail = st.lastFailureAt > 0 && now - st.lastFailureAt < COOLDOWN_MS
        val stale = s.lastSeen > 0 && now - s.lastSeen > STALE_MS
        val mirror = s.source == "espejo"
        val total = (0.30 * speed + 0.20 * pingN + 0.10 * uptimeN + 0.10 * loadN + 0.30 * trust -
            (if (recentFail) 0.25 else 0.0) - (if (stale) 0.10 else 0.0) - (if (mirror) 0.04 else 0.0)).coerceIn(0.0, 1.0)

        val reason = when {
            recentFail -> "Falló hace poco; se prueba al final"
            stale -> "No salió en la última lista; puede estar caído"
            st.successes >= 2 && trust >= 0.7 -> "Te ha funcionado ${st.successes} veces"
            s.speedMbps >= 30 && s.pingMs <= 80 -> "Rápido y con poca latencia"
            s.pingMs <= 80 -> "Latencia baja"
            s.speedMbps >= 30 -> "Buena velocidad"
            s.sessions > 150 -> "Muy concurrido"
            else -> "Servidor disponible"
        }
        return RankedServer(s, total, if (mirror) "$reason · espejo comunitario" else reason)
    }

    fun groupByCountry(ranked: List<RankedServer>): List<CountryInfo> =
        ranked.groupBy { it.server.countryCode }
            .map { (code, list) -> CountryInfo(code, list.first().server.countryName, list) }
            .sortedBy { it.name }
}

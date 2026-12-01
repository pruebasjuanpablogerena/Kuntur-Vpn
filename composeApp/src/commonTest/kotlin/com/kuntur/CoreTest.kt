package com.kuntur

import com.kuntur.core.SafeConfig
import com.kuntur.core.SpanishNames
import com.kuntur.core.vpngate.VpnGateClient
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import com.kuntur.core.ServerCache
import com.kuntur.core.VpnServer
import com.kuntur.core.dns.DnsPacket
import com.kuntur.core.dns.DomainHeuristics
import com.kuntur.core.dns.DomainMatcher
import com.kuntur.core.vpngate.ConfigSanitizer
import com.kuntur.core.vpngate.SanitizeResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CoreTest {
    private val goodConfig = """
        client
        dev tun
        proto udp
        remote 1.2.3.4 1194
        cipher AES-128-CBC
        <ca>
        -----BEGIN CERTIFICATE-----
        abc
        -----END CERTIFICATE-----
        </ca>
    """.trimIndent()

    @Test
    fun acceptsNormalConfigAndForcesNoScripts() {
        val r = ConfigSanitizer.sanitize(goodConfig)
        assertTrue(r is SanitizeResult.Ok)
        assertTrue(r.config.text.contains("script-security 0"))
    }

    @Test
    fun rejectsConfigsThatRunCommands() {
        val bad = goodConfig + "\nscript-security 2\nup /bin/sh"
        assertTrue(ConfigSanitizer.sanitize(bad) is SanitizeResult.Rejected)
    }

    @Test
    fun rejectsNoEncryption() {
        val bad = goodConfig.replace("AES-128-CBC", "none")
        assertTrue(ConfigSanitizer.sanitize(bad) is SanitizeResult.Rejected)
    }

    @Test
    fun matcherBlocksSubdomains() {
        val m = DomainMatcher(setOf("ads.example.com"))
        assertTrue(m.isBlocked("x.y.ads.example.com"))
        assertFalse(m.isBlocked("example.com"))
    }

    @Test
    fun heuristicsFlagRandomLookingDomains() {
        assertTrue(DomainHeuristics.assess("xk3j9q2vzp8w7m1n4b.top").suspicious)
        assertFalse(DomainHeuristics.assess("www.wikipedia.org").suspicious)
    }

    @Test
    fun dnsParsesQuestionAndSinkholes() {
        // consulta A para "ab.cd"
        val q = byteArrayOf(
            0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0,
            2, 'a'.code.toByte(), 'b'.code.toByte(), 2, 'c'.code.toByte(), 'd'.code.toByte(), 0,
            0, 1, 0, 1,
        )
        val parsed = DnsPacket.parseQuestion(q)
        assertNotNull(parsed)
        assertEquals("ab.cd", parsed.first)
        val answer = DnsPacket.sinkhole(q, parsed.second)
        assertEquals(parsed.second + 16, answer.size)
    }

    @Test
    fun blockingNeedsMoreEvidenceThanWarning() {
        assertTrue(DomainHeuristics.BLOCK > DomainHeuristics.SUSPICIOUS)
        assertTrue(DomainHeuristics.assess("xk3j9q2vzp8w7m1n4b5c6d.top").score >= DomainHeuristics.BLOCK)
        assertFalse(DomainHeuristics.assess("www.google.com").score >= DomainHeuristics.BLOCK)
        assertFalse(DomainHeuristics.assess("93.184.216.34").score >= DomainHeuristics.BLOCK)
    }

    private fun srv(ip: String, cc: String, seen: Long) = VpnServer(
        ip, "h$ip", ip, cc, "Country", 10, 5.0, 1, 2.0, 3, "2weeks", "op",
        SafeConfig("client\nremote 1.2.3.4 1194\n<ca>\nx\n</ca>\nscript-security 0\n", emptyList()), seen,
    )

    @Test
    fun serverCacheKeepsRecentServersAndDropsOldOnes() {
        val now = 10L * 24 * 3600 * 1000
        val fresh = listOf(srv("1.1.1.1", "JP", 0))
        val cached = listOf(srv("2.2.2.2", "US", now - 3_600_000), srv("3.3.3.3", "US", now - 9L * 24 * 3600 * 1000))
        val merged = ServerCache.merge(fresh, cached, now)
        assertEquals(setOf("1.1.1.1", "2.2.2.2"), merged.map { it.id }.toSet())
        val decoded = ServerCache.decode(ServerCache.encode(merged))
        assertEquals(2, decoded.size)
        assertTrue(decoded.any { it.countryCode == "US" })
    }

    @Test
    fun sanitizingTwiceGivesTheSameResult() {
        val first = ConfigSanitizer.sanitize(goodConfig) as SanitizeResult.Ok
        val second = ConfigSanitizer.sanitize(first.config.text)
        assertTrue(second is SanitizeResult.Ok)
        assertEquals(first.config.text, second.config.text)
    }

    @Test
    fun cacheCapsEachCountrySoOneCountryDoesNotCrowdOutOthers() {
        val now = 1_000_000_000L
        val many = (1..100).map { srv("9.9.9.$it", "JP", 0) } + srv("8.8.8.8", "US", 0)
        val merged = ServerCache.merge(many, emptyList(), now)
        assertEquals(30, merged.count { it.countryCode == "JP" })
        assertEquals(1, merged.count { it.countryCode == "US" })
    }

    @Test
    fun spanishCountryNames() {
        assertEquals("Estados Unidos", SpanishNames.of("US"))
        assertEquals("Japón", SpanishNames.of("jp"))
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun parsesMirrorCsvTagsSourceAndUsesSpanishName() {
        val cfg = "client\ndev tun\nproto udp\nremote 5.6.7.8 1194\ncipher AES-128-CBC\n<ca>\nx\n</ca>\n"
        val b64 = Base64.encode(cfg.encodeToByteArray())
        val csv = "*vpn_servers\n#HostName,IP,Score,Ping,Speed,CountryLong,CountryShort,NumVpnSessions,Uptime,TotalUsers,TotalTraffic,LogType,Operator,Message,OpenVPN_ConfigData_Base64\n" +
            "vpn1,5.6.7.8,100,10,50000000,United States,US,5,86400000,10,1000,2weeks,op,msg,$b64\n*\n"
        val r = VpnGateClient().parse(csv, "espejo")
        assertEquals(1, r.servers.size)
        assertEquals("Estados Unidos", r.servers[0].countryName)
        assertEquals("espejo", r.servers[0].source)
    }
}

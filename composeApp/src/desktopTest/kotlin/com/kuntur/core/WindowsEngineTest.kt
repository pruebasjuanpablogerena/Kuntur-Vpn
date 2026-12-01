package com.kuntur.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WindowsEngineTest {
    @Test
    fun parsesRealtimeAndHistoryStates() {
        assertEquals("CONNECTED", parseStateLine(">STATE:1700000000,CONNECTED,SUCCESS,10.8.0.2,1.2.3.4,1194,,"))
        assertEquals("CONNECTING", parseStateLine("1700000000,CONNECTING,,,,,,"))
        assertNull(parseStateLine(">INFO:OpenVPN Management Interface Version 5"))
        assertNull(parseStateLine("END"))
    }

    @Test
    fun configBuilderOnlyAcceptsIpv4Dns() {
        val cfg = SafeConfig("client\nremote 1.2.3.4 1194\n", emptyList())
        val text = ConfigBuilder.build(cfg, listOf("94.140.14.14", "evil\nscript-security 2"), listOf("block-outside-dns"))
        assertEquals(true, text.contains("dhcp-option DNS 94.140.14.14"))
        assertEquals(false, text.contains("evil"))
        assertEquals(true, text.contains("block-outside-dns"))
    }
}

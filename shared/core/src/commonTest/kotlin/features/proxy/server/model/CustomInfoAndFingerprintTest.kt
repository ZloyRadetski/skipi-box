// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CustomInfoAndFingerprintTest {
    private val config =
        """{"outbounds":[{"tag":"proxy","protocol":"VLESS","settings":{"address":"Edge.example.com","port":443},"streamSettings":{"network":"ws","security":"tls"}}]}"""

    @Test
    fun infoAndTransportDescribeThePrimaryOutbound() {
        val server = Custom(remarks = "Raw", configJson = config)

        assertEquals(ProxyServerInfo("Raw", "Edge.example.com:443", "JSON (VLESS)"), server.getInfo())
        assertEquals("WS • TLS", server.getTransportDisplay())
        assertEquals(ProxyServerInfo("Raw", "Edge.example.com:443", "JSON (VLESS)") to "WS • TLS", server.infoAndTransportDisplay())
        assertEquals("Raw", server.displayRemarks())
    }

    @Test
    fun fingerprintCoversProtocolEndpointAndSettings() {
        assertEquals(
            """custom|vless|edge.example.com:443|{"address":"Edge.example.com","port":443}|{"network":"ws","security":"tls"}""",
            Custom(configJson = config).connectionFingerprint(),
        )
    }

    @Test
    fun fingerprintWithoutAPrimaryOutboundCoversTheEndpointAndTheText() {
        val text = """{"outbounds":[{"tag":"direct","protocol":"freedom","settings":{"address":"edge.example.com","port":80}}]}"""

        assertEquals("custom|edge.example.com:80|${text.hashCode()}", Custom(configJson = " $text ").connectionFingerprint())
    }

    @Test
    fun invalidJsonStillHasInfoAndFingerprint() {
        val server = Custom(remarks = "Broken", configJson = "nope")

        assertEquals(ProxyServerInfo("Broken", "0 outbounds", "JSON"), server.getInfo())
        assertNull(server.getTransportDisplay())
        assertEquals("custom||${"nope".hashCode()}", server.connectionFingerprint())
    }

    @Test
    fun infoTransportAndRemarksMatchForOtherServers() {
        val server = HTTP(remarks = "Web", server = "edge.example.com", port = "443")

        assertEquals(server.getInfo() to server.getTransportDisplay(), server.infoAndTransportDisplay())
        assertEquals(server.getInfo().remarks, server.displayRemarks())
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlinx.serialization.json.Json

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

    @Test
    fun aRepeatedInfoCallDoesNotParseTheConfigAgain() {
        val server = Custom(remarks = "Raw", configJson = config)

        val first = server.getInfo()
        server.remarks = "Renamed"
        val second = server.getInfo()

        // The summary strings are built by the parse, so the same instances mean there was no second one.
        assertSame(first.address, second.address)
        assertSame(first.protocol, second.protocol)
        assertEquals("Renamed", second.remarks)
    }

    @Test
    fun aChangedConfigIsSummarisedAgain() {
        val server = Custom(remarks = "Raw", configJson = config)
        server.getInfo()

        server.configJson = config.replace("443", "8443")
        assertEquals("Edge.example.com:8443", server.getInfo().address)

        server.update(Custom(remarks = "Other", configJson = "nope"))
        assertEquals(ProxyServerInfo("Other", "0 outbounds", "JSON"), server.getInfo())
    }

    @Test
    fun theRememberedSummaryIsNotPartOfTheModel() {
        val read = Custom(remarks = "Raw", configJson = config).also { it.getInfo() }
        val unread = Custom(remarks = "Raw", configJson = config)

        assertEquals(unread, read)
        assertEquals(unread.hashCode(), read.hashCode())
        assertEquals(Json.encodeToString(unread), Json.encodeToString(read))
        assertEquals(read, Json.decodeFromString<Custom>(Json.encodeToString(read)))
        assertEquals(
            "Edge.example.com:8443",
            read.copy(configJson = config.replace("443", "8443")).getInfo().address,
        )
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.config.TrafficConfigAndroidSettings
import features.config.TrafficConfigState
import features.config.withSkipiSettingsInRawConfig
import features.proxy.server.model.Custom
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.encodePersistedProxyServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Each value of the active profile reaches what Desktop starts: the Core config or the TUN interface. */
class DesktopProfileEveryValueTest {
    private val settings = TrafficConfigAndroidSettings(
        enableSniffing = true,
        enableSniffingRouteOnly = false,
        enableMux = true,
        muxConcurrency = "4",
        muxXudpConcurrency = "12",
        muxXudpProxyUdp443 = 2,
        enableFragment = true,
        fragmentPackets = "1-3",
        fragmentLength = "10-20",
        fragmentInterval = "5-6",
        enableVpnLocalDns = true,
        enableFakeDns = true,
        tunVpnDns = "9.9.9.9",
        proxyDns = listOf("https://9.9.9.9/dns-query"),
        directDns = listOf("https://223.5.5.5/dns-query"),
        directDnsDomains = listOf("domain:corp.example.com"),
        dnsHosts = listOf("my.example.com:203.0.113.5"),
        routeDomainStrategy = 2,
        fakeDnsIpPool = "198.19.0.0/16",
        fakeDnsPoolSize = 777,
    )

    private fun profile(
        values: TrafficConfigAndroidSettings = settings,
        general: String = "ipv6 = true\nprefer-ipv6 = true",
    ): DesktopStoredConfig {
        val state = TrafficConfigState(
            id = 1,
            name = "Every value",
            rawConfig = "[General]\n$general\n\n[Rule]\nFINAL,PROXY\n",
            androidSettings = values,
        ).withSkipiSettingsInRawConfig()
        return DesktopStoredConfig(id = state.id, name = state.name, content = state.rawConfig)
    }

    private val vless = ProxyServer.parse(
        "vless://8b4a2b20-c533-4d13-a3e0-bb0a8d7eb9c6@alpha.example.com:443?security=tls&type=tcp#Alpha",
    )

    private val rawServer = Custom(
        remarks = "Raw",
        overrideInboundAndDns = true,
        configJson = """{"outbounds":[{"tag":"my-proxy","protocol":"vless","settings":{"vnext":[{"address":"edge.example.com","port":443,"users":[{"id":"00000000-0000-0000-0000-000000000000","encryption":"none"}]}]}}]}""",
    )

    private fun generated(
        config: DesktopStoredConfig,
        server: ProxyServer<*> = vless,
        answerTunDns: Boolean = true,
    ): JsonObject = Json.parseToJsonElement(
        buildProfileConfigGenerated(
            profile = config,
            serverLibrary = DesktopServerLibrary(
                selectedServerId = 1,
                servers = listOf(DesktopStoredProxyServer(1, server.encodePersistedProxyServer())),
            ),
            options = DesktopAppSettings().toLocalProxyXrayConfigOptions(),
            answerTunDns = answerTunDns,
        ).json,
    ).jsonObject

    private fun JsonObject.child(name: String) = getValue(name).jsonObject
    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content
    private fun JsonObject.outbounds() = getValue("outbounds").jsonArray.map { it.jsonObject }
    private fun JsonObject.sniffing() = getValue("inbounds").jsonArray.map { it.jsonObject }
        .first { it.text("protocol") == "socks" }.child("sniffing")
    private fun JsonObject.destOverrides() = sniffing().getValue("destOverride").jsonArray.map { it.jsonPrimitive.content }
    private fun JsonObject.dnsServers() = child("dns").getValue("servers").jsonArray.map { it.toString() }

    @Test
    fun sniffingFollowsTheProfile() {
        val root = generated(profile())
        assertEquals("true", root.sniffing().text("enabled"))
        assertEquals("false", root.sniffing().text("routeOnly"))

        val off = generated(profile(settings.copy(enableSniffing = false, enableSniffingRouteOnly = true)))
        assertEquals("false", off.sniffing().text("enabled"))
        assertEquals("true", off.sniffing().text("routeOnly"))
    }

    @Test
    fun muxFollowsTheProfile() {
        val mux = generated(profile()).outbounds().first { "mux" in it }.child("mux")

        assertEquals("4", mux.text("concurrency"))
        assertEquals("12", mux.text("xudpConcurrency"))
        assertEquals("skip", mux.text("xudpProxyUDP443"))
        assertTrue(generated(profile(settings.copy(enableMux = false))).outbounds().none { "mux" in it })
    }

    @Test
    fun fragmentFollowsTheProfile() {
        val fragment = generated(profile()).outbounds().first { it.text("tag") == "fragment" }
            .child("settings").child("fragment")

        assertEquals("1-3", fragment.text("packets"))
        assertEquals("10-20", fragment.text("length"))
        assertEquals("5-6", fragment.text("interval"))
        assertTrue(
            generated(profile(settings.copy(enableFragment = false))).outbounds().none { it.text("tag") == "fragment" },
        )
    }

    @Test
    fun dnsAndRoutingValuesFollowTheProfile() {
        val root = generated(profile())
        val dns = root.child("dns")

        assertTrue(root.dnsServers().any { "https://9.9.9.9/dns-query" in it })
        val direct = root.dnsServers().first { "https://223.5.5.5/dns-query" in it }
        assertTrue("domain:corp.example.com" in direct)
        assertEquals("203.0.113.5", dns.child("hosts").text("my.example.com"))
        assertEquals("UseIP", dns.text("queryStrategy"))
        assertEquals("IPOnDemand", root.child("routing").text("domainStrategy"))
    }

    @Test
    fun fakeDnsFollowsTheProfileWhenCoreAnswersTheTunDns() {
        listOf(vless, rawServer).forEach { server ->
            val root = generated(profile(), server)

            assertEquals("198.19.0.0/16", root.child("fakeDns").text("ipPool"))
            assertEquals("777", root.child("fakeDns").text("poolSize"))
            assertEquals("\"fakedns\"", root.dnsServers().first())
            assertTrue("fakedns" in root.destOverrides(), root.destOverrides().toString())
        }
    }

    @Test
    fun fakeDnsStaysOffWhenTurnedOffOrWhenNobodyAsksCoreForNames() {
        listOf(vless, rawServer).forEach { server ->
            val off = generated(profile(settings.copy(enableFakeDns = false)), server)
            val noTunDns = generated(profile(), server, answerTunDns = false)

            listOf(off, noTunDns).forEach { root ->
                assertNull(root["fakeDns"])
                assertFalse("fakedns" in root.destOverrides())
                assertFalse("\"fakedns\"" in root.dnsServers())
            }
        }
    }

    @Test
    fun theTunInterfaceAndItsDnsFollowTheProfile() {
        val tun = DesktopAppSettings(enableTunMode = true)
        val library = DesktopConfigLibrary(selectedConfigId = 1, configs = listOf(profile()))

        val plan = desktopTunInterfacePlan(tun, library, macInterfaces = null)

        assertEquals(listOf("9.9.9.9"), plan.dnsServers)
        assertTrue(plan.addresses.any { ":" in it.address })
        assertTrue(desktopAnswersTunDns(tun, library))

        val noLocalDns = DesktopConfigLibrary(
            selectedConfigId = 1,
            configs = listOf(profile(settings.copy(enableVpnLocalDns = false), general = "ipv6 = false")),
        )
        assertFalse(desktopAnswersTunDns(tun, noLocalDns))
        assertTrue(desktopTunInterfacePlan(tun, noLocalDns, macInterfaces = null).addresses.none { ":" in it.address })
    }
}

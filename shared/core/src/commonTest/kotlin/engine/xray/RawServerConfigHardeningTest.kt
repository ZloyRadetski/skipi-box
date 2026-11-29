// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import features.proxy.server.model.Custom
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Xray-core matches section names case-insensitively, so no spelling of an untrusted section may survive. */
class RawServerConfigHardeningTest {
    private val untrusted = """
        {
          "LOG": {"access": "/imported/access.log", "error": "/imported/error.log"},
          "Log": {"loglevel": "debug"},
          "log": {"access": "/imported/lower.log"},
          "API": {"listen": "0.0.0.0:1"},
          "api": {"listen": "0.0.0.0:2"},
          "Metrics": {"listen": "0.0.0.0:3"},
          "REVERSE": {"portals": []},
          "INBOUNDS": [{"tag": "imported", "listen": "0.0.0.0", "port": 4}],
          "outbounds": [{"protocol": "vless", "tag": "proxy"}],
          "policy": {"levels": {}}
        }
    """.trimIndent()

    private val appLog = buildJsonObject { put("loglevel", "warning") }

    private fun build(
        layout: RawServerConfigLayout,
        override: Boolean,
        configJson: String = untrusted,
        skipiRouting: CustomSkipiRouting? = null,
    ): JsonObject = Json.parseToJsonElement(
        buildRawServerConfig(
            RawServerConfigInput(
                server = Custom(remarks = "raw", overrideInboundAndDns = override, configJson = configJson),
                inbounds = listOf(buildJsonObject { put("tag", XrayTags.VPN_TUN_INBOUND) }),
                log = appLog,
                buildDnsPlan = {
                    XrayDnsPlan(
                        servers = buildJsonArray {},
                        queryStrategy = "UseIPv4",
                        tag = XrayTags.PROXY_DNS,
                        hosts = buildJsonObject {},
                        fakeDns = null,
                        nonIpQueryFallback = XrayDnsTcpFallback("192.0.2.53"),
                        routingOptions = XrayDnsRoutingOptions(routeProxyDns = true, routeDirectDns = true),
                    )
                },
                directOutbound = buildFreedomOutbound(XrayTags.DIRECT, "UseIPv4"),
                enableLocalDns = true,
                dnsHijackInboundTags = listOf(XrayTags.VPN_TUN_INBOUND),
                skipiRouting = skipiRouting,
                layout = layout,
            ),
        ).json,
    ).jsonObject

    private fun JsonObject.keysNamed(name: String) = keys.filter { it.equals(name, ignoreCase = true) }

    private fun check(layout: RawServerConfigLayout, override: Boolean) {
        val result = build(layout, override)
        val context = "$layout override=$override: ${result.keys}"

        assertEquals(listOf("log"), result.keysNamed("log"), context)
        assertEquals(appLog, result["log"], context)
        listOf("api", "metrics", "reverse").forEach { assertTrue(result.keysNamed(it).isEmpty(), context) }
        assertTrue(result.containsKey("policy"), context)
        // The application's inbounds replace the imported ones in these cases. The compact layout without the
        // override keeps the JSON's own inbounds, so nothing is asserted about them there.
        if (override || layout == RawServerConfigLayout.Pretty) {
            assertEquals(listOf("inbounds"), result.keysNamed("inbounds"), context)
            assertEquals(
                listOf(XrayTags.VPN_TUN_INBOUND),
                result.getValue("inbounds").jsonArray.map { it.jsonObject["tag"]?.jsonPrimitive?.content },
                context,
            )
        }
    }

    @Test
    fun compactWithOverrideDropsUntrustedSections() = check(RawServerConfigLayout.Compact, override = true)

    @Test
    fun compactWithoutOverrideDropsUntrustedSections() = check(RawServerConfigLayout.Compact, override = false)

    @Test
    fun prettyWithOverrideDropsUntrustedSections() = check(RawServerConfigLayout.Pretty, override = true)

    @Test
    fun prettyWithoutOverrideDropsUntrustedSections() = check(RawServerConfigLayout.Pretty, override = false)

    @Test
    fun aDifferentlyCasedObservatoryCannotSitBesideSkipisOwn() {
        val result = build(
            layout = RawServerConfigLayout.Compact,
            override = true,
            configJson = """{"Observatory": {"subjectSelector": ["imported"]},
                "outbounds": [{"protocol": "vless", "tag": "proxy"}]}""",
            skipiRouting = CustomSkipiRouting(
                domainStrategy = null,
                rules = { emptyList() },
                extras = {
                    CustomSkipiExtras(
                        observatory = buildJsonObject {
                            put("subjectSelector", JsonArray(listOf(JsonPrimitive("skipi-member"))))
                        },
                    )
                },
            ),
        )

        assertEquals(listOf("observatory"), result.keysNamed("observatory"))
        val subjects = result.getValue("observatory").jsonObject.getValue("subjectSelector").jsonArray
            .map { it.jsonPrimitive.content }
        assertTrue("skipi-member" in subjects, "$subjects")
        assertFalse(result.containsKey("Observatory"))
    }
}

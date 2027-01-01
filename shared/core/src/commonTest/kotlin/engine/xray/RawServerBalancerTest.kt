// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import features.proxy.server.model.Custom
import features.proxy.server.model.customXrayConfigMemberNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** A raw JSON server that balances by itself: SKIPI's rules must use its balancer, not its first server. */
class RawServerBalancerTest {
    private val balancing = """
        {
          "skipi": {"members": {"node-a": "Alpha", "node-b": "Beta", "broken": 5}},
          "outbounds": [
            {"tag": "node-a", "protocol": "vless", "settings": {"address": "a.example", "port": 443}},
            {"tag": "node-b", "protocol": "vless", "settings": {"address": "b.example", "port": 443}},
            {"tag": "spare-loop", "protocol": "loopback", "settings": {"inboundTag": "spare"}},
            {"tag": "direct", "protocol": "freedom"}
          ],
          "routing": {
            "rules": [
              {"domain": ["domain:own.example"], "outboundTag": "direct"},
              {"inboundTag": ["spare"], "balancerTag": "second"},
              {"type": "field", "network": "tcp,udp", "balancerTag": "main"}
            ],
            "balancers": [
              {"tag": "main", "selector": ["node-"], "fallbackTag": "direct"},
              {"tag": "second", "selector": ["node-b"], "fallbackTag": "node-b"}
            ]
          },
          "burstObservatory": {"subjectSelector": ["node-"], "pingConfig": {"interval": "1m"}}
        }
    """.trimIndent()

    private val rule = buildJsonObject {
        put("domain", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("domain:rule.example")) })
        put("outboundTag", "node-a")
    }

    private fun build(
        json: String = balancing,
        skipi: CustomSkipiRouting? = CustomSkipiRouting(domainStrategy = null, rules = { listOf(rule) }),
        strict: Boolean = false,
    ): JsonObject = Json.parseToJsonElement(
        buildRawServerConfig(
            RawServerConfigInput(
                server = Custom(remarks = "Auto", configJson = json),
                inbounds = emptyList(),
                log = buildJsonObject {},
                buildDnsPlan = {
                    XrayDnsPlan(
                        servers = buildJsonArray {},
                        queryStrategy = "UseIPv4",
                        tag = XrayTags.PROXY_DNS,
                        hosts = buildJsonObject {},
                        fakeDns = null,
                        nonIpQueryFallback = XrayDnsTcpFallback("1.1.1.1"),
                        routingOptions = XrayDnsRoutingOptions(routeProxyDns = true, routeDirectDns = false),
                    )
                },
                directOutbound = buildFreedomOutbound(XrayTags.DIRECT, "UseIPv4"),
                enableLocalDns = false,
                dnsHijackInboundTags = emptyList(),
                skipiRouting = skipi,
                strictFullTunnel = strict,
                layout = RawServerConfigLayout.Compact,
            ),
        ).json,
    ).jsonObject

    private fun JsonObject.rules() = getValue("routing").jsonObject.getValue("rules").jsonArray.map { it.jsonObject }
    private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.content
    private fun JsonObject.fallbacks() = getValue("routing").jsonObject.getValue("balancers").jsonArray
        .associate { it.jsonObject.text("tag") to it.jsonObject.text("fallbackTag") }

    @Test
    fun skipiRulesAndTheProxyDnsGoToTheServersOwnBalancer() {
        val rules = build().rules()
        val proxied = rules.single { "domain" in it }
        assertEquals("main", proxied.text("balancerTag"))
        assertFalse("outboundTag" in proxied)
        val dns = rules.single { it["inboundTag"]?.jsonArray?.single()?.jsonPrimitive?.content == XrayTags.PROXY_DNS }
        assertEquals("main", dns.text("balancerTag"))
    }

    @Test
    fun theServersOwnReserveBehindALoopbackKeepsWorking() {
        val spare = build().rules().single { it["inboundTag"]?.jsonArray?.single()?.jsonPrimitive?.content == "spare" }
        assertEquals("second", spare.text("balancerTag"))
    }

    @Test
    fun whatSkipiRulesSendToTheProxyNeverFallsBackToDirect() {
        assertEquals(mapOf<String?, String?>("main" to "node-a", "second" to "node-b"), build().fallbacks())
    }

    @Test
    fun withoutSkipiRulesTheServersOwnRoutingStays() {
        val config = build(skipi = null)
        assertEquals(listOf("direct", null, null), config.rules().drop(1).map { it.text("outboundTag") })
        assertEquals("direct", config.fallbacks()["main"])
    }

    @Test
    fun theStrictTunnelClosesTheBalancersWayOut() {
        val config = build(skipi = null, strict = true)
        assertEquals("node-a", config.fallbacks()["main"])
        assertEquals("main", config.rules().last().text("balancerTag"))
    }

    @Test
    fun aGroupNamedByARuleIsProbedByTheServersOwnProber() {
        val config = build(
            skipi = CustomSkipiRouting(
                domainStrategy = null,
                rules = { listOf(rule) },
                extras = {
                    CustomSkipiExtras(
                        observatory = buildXrayObservatory(selectors = listOf("4-policy-")),
                    )
                },
            ),
        )
        assertFalse("observatory" in config)
        assertEquals(
            listOf("node-", "4-policy-"),
            config.getValue("burstObservatory").jsonObject.getValue("subjectSelector").jsonArray.map { it.jsonPrimitive.content },
        )
    }

    @Test
    fun aServerWithoutABalancerOfItsOwnKeepsItsOutbound() {
        val single = """{"outbounds":[{"tag":"node-a","protocol":"vless"}]}"""
        assertEquals("node-a", build(json = single).rules().single { "domain" in it }.text("outboundTag"))
    }

    @Test
    fun theProviderNamesTheMembersAndCoreNeverSeesIt() {
        assertEquals(mapOf("node-a" to "Alpha", "node-b" to "Beta"), customXrayConfigMemberNames(balancing))
        assertEquals(emptyMap(), customXrayConfigMemberNames("{}"))
        assertEquals(emptyMap(), customXrayConfigMemberNames("not json"))
        assertFalse("skipi" in build())
        assertFalse("skipi" in build(skipi = null))
    }
}

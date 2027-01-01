// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import features.routing.model.RouteRule
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GroupRoutingTest {
    private fun routing(rules: String, strategy: String = "IPIfNonMatch") = Json.parseToJsonElement(
        """
            {
              "outbounds": [
                {"tag": "node", "protocol": "vless"},
                {"tag": "straight", "protocol": "freedom"},
                {"tag": "nowhere", "protocol": "blackhole"},
                {"tag": "dns-out", "protocol": "dns"}
              ],
              "routing": {"domainStrategy": "$strategy", "rules": [$rules]}
            }
        """.trimIndent(),
    ).jsonObject.toGroupRouting()

    @Test
    fun theRulesKeepTheirOrderConditionsAndTargets() {
        val result = assertNotNull(
            routing(
                """
                    {"type": "field", "domain": ["geosite:ads"], "outboundTag": "nowhere"},
                    {"type": "field", "port": 443, "network": "udp", "outboundTag": "nowhere"},
                    {"domain": ["domain:example"], "outboundTag": "straight"},
                    {"ip": ["geoip:private"], "port": "80,443", "outboundTag": "straight"},
                    {"protocol": ["bittorrent", "quic"], "outboundTag": "straight"},
                    {"domain": ["domain:far.example"], "balancerTag": "auto"},
                    {"type": "field", "network": "tcp,udp", "balancerTag": "auto"}
                """,
            ),
        )
        assertEquals(1, result.domainStrategy)
        assertEquals(
            listOf(
                RouteRule(id = 1, outboundTag = "block", domain = listOf("geosite:ads")),
                RouteRule(id = 2, outboundTag = "block", port = "443", network = "udp"),
                RouteRule(id = 3, outboundTag = "direct", domain = listOf("domain:example")),
                RouteRule(id = 4, outboundTag = "direct", ip = listOf("geoip:private"), port = "80,443"),
                RouteRule(id = 5, outboundTag = "direct", protocol = "bittorrent,quic"),
                RouteRule(id = 6, outboundTag = "proxy", domain = listOf("domain:far.example")),
            ),
            result.rules,
        )
    }

    /** The app has its own rules for DNS, and a condition it cannot express must not turn into a wider rule. */
    @Test
    fun whatTheAppDoesItselfOrCannotExpressIsLeftOut() {
        assertNull(
            routing(
                """
                    {"inboundTag": ["dns-in"], "outboundTag": "straight"},
                    {"port": "53", "outboundTag": "dns-out"},
                    {"domain": ["domain:example"], "source": ["10.0.0.0/8"], "outboundTag": "straight"}
                """,
            ),
        )
    }

    @Test
    fun theDomainStrategyIsKept() {
        fun strategy(name: String) = routing("""{"domain": ["domain:a"], "outboundTag": "straight"}""", name)?.domainStrategy
        assertEquals(listOf<Int?>(0, 1, 2), listOf("AsIs", "IPIfNonMatch", "IPOnDemand").map(::strategy))
        assertEquals(0, strategy("something"))
    }

    private val own = GroupRouting(
        1,
        listOf(
            RouteRule(id = 1, domain = listOf("domain:a"), outboundTag = "direct"),
            RouteRule(id = 2, domain = listOf("domain:b"), outboundTag = "block"),
        ),
    )
    private val group = StrategyGroup(remarks = "Auto", proxyServerIds = listOf(1), sourceRouting = own)

    @Test
    fun theGroupsRulesApplyOnlyWhileTheAppHasNone() {
        assertEquals(own, group.providedRouting(emptyList(), "proxy", strictFullTunnel = false))
        assertEquals(own, group.providedRouting(listOf(RouteRule(domain = listOf("x"), enabled = false)), " ", strictFullTunnel = false))
        assertNull(group.providedRouting(listOf(RouteRule(domain = listOf("x"))), "proxy", strictFullTunnel = false))
        assertNull(group.providedRouting(emptyList(), "direct", strictFullTunnel = false))
        assertNull(group.copy(sourceRouting = null).providedRouting(emptyList(), "proxy", strictFullTunnel = false))
    }

    @Test
    fun theStrictTunnelSwitchesOffTheGroupsDirectRules() {
        val strict = assertNotNull(group.providedRouting(emptyList(), "proxy", strictFullTunnel = true))
        assertEquals(listOf(false, true), strict.rules.map { it.enabled })
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.proxy

import features.proxy.server.model.Custom
import features.proxy.server.model.LeastLoadSettings
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.StrategyGroupConstants
import features.proxy.server.model.VLESS
import features.proxy.server.model.displayRemarks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** A balancer whose provider names its members becomes a proxy group of the subscription, in the balancer's place. */
class SubscriptionBalancerGroupTest {
    private val alpha = raw("Alpha")
    private val beta = raw("Beta")
    private val leastLoad = """{"type":"leastLoad","settings":{"expected":2,"baselines":["1s","2s"],"maxRTT":"3s","tolerance":0.1}}"""

    @Test
    fun theBalancerTakesItsPlaceAsAGroupOfTheSameServersWithTheSameSettings() {
        val result = refresh(emptyList(), balancer("Auto"), alpha, beta)

        assertEquals(listOf("Auto", "Alpha", "Beta"), result.names())
        val row = result.servers.first()
        val group = assertIs<StrategyGroup>(row.server)
        assertEquals(1, row.groupId)
        assertEquals(listOf(result.idOf("Alpha"), result.idOf("Beta")), group.proxyServerIds)
        assertEquals(StrategyGroupConstants.TYPE_LEAST_LOAD, group.strategy)
        assertEquals(LeastLoadSettings(2, listOf("1s", "2s"), "3s", 0.1, 4), group.leastLoad)
        // The rules of the balancer's own JSON come along, so the group routes like the servers next to it.
        assertEquals(listOf(listOf("domain:near.example") to "direct"), group.sourceRouting?.rules?.map { it.domain to it.outboundTag })
        assertEquals(listOf("https://check.example/", "1m", "4s"), listOf(group.probeUrl, group.probeInterval, group.probeTimeout))
        assertEquals(result.servers.size, result.servers.map { it.id }.toSet().size)
        assertTrue(result.nextServerId > result.servers.maxOf { it.id })
    }

    @Test
    fun aLowestPingBalancerKeepsItsStrategy() {
        val result = refresh(emptyList(), balancer("Auto", strategy = """{"type":"leastPing"}"""), alpha, beta)
        val group = assertIs<StrategyGroup>(result.servers.first().server)
        assertEquals(StrategyGroupConstants.TYPE_LEAST_PING, group.strategy)
        assertEquals(null, group.leastLoad)
    }

    @Test
    fun aRefreshKeepsTheGroupAndReplacesWhatTheUserChanged() {
        val first = refresh(emptyList(), balancer("Auto"), alpha, beta)
        val id = first.idOf("Auto")
        val edited = first.servers.map { row ->
            (row.server as? StrategyGroup)?.let { row.copy(server = it.copy(proxyServerIds = listOf(first.idOf("Beta"))), latency = "40 ms") } ?: row
        }

        // The provider renamed it too: the balancer's own tag still says which one it is.
        val second = refresh(edited, balancer("Auto 2"), alpha, beta, selected = id, next = first.nextServerId)

        assertEquals(id, second.idOf("Auto 2"))
        assertEquals(id, second.selectedServerId)
        assertEquals("40 ms", second.servers.first().latency)
        assertEquals(first.idOf("Alpha"), second.idOf("Alpha"))
        assertEquals(listOf(second.idOf("Alpha"), second.idOf("Beta")), (second.servers.first().server as StrategyGroup).proxyServerIds)
        assertEquals(3, second.servers.size)
    }

    @Test
    fun aBalancerStoredAsARawServerBecomesAGroupUnderTheSameId() {
        val stored = listOf(ProxyServerRow(5, 1, balancer("Auto")), ProxyServerRow(6, 1, alpha), ProxyServerRow(7, 1, beta))
        val result = refresh(stored, balancer("Auto"), alpha, beta, selected = 5, next = 8)

        assertEquals(listOf(5, 6, 7), result.servers.map { it.id })
        assertIs<StrategyGroup>(result.servers.first().server)
        assertEquals(5, result.selectedServerId)
    }

    @Test
    fun aBalancerTheProviderDroppedGoesAwayAndTheUsersOwnGroupsStay() {
        val first = refresh(emptyList(), balancer("Auto"), alpha, beta)
        val own = ProxyServerRow(50, 1, StrategyGroup(remarks = "Mine", proxyServerIds = listOf(first.idOf("Alpha"))))
        val result = refresh(first.servers + own, alpha, beta, next = 60)

        assertEquals(listOf("Alpha", "Beta", "Mine"), result.names())
        assertEquals(listOf(first.idOf("Alpha")), (result.servers.last().server as StrategyGroup).proxyServerIds)
    }

    @Test
    fun aBalancerSentTwiceGetsTwoIds() {
        val first = refresh(emptyList(), balancer("Auto"), alpha, beta)
        val result = refresh(first.servers, balancer("Auto"), balancer("Auto"), alpha, beta, next = first.nextServerId)
        assertEquals(4, result.servers.map { it.id }.toSet().size)
    }

    @Test
    fun aBalancerWithAServerTheSubscriptionDoesNotListStaysARawServer() {
        val result = refresh(emptyList(), balancer("Auto"), alpha)
        assertIs<Custom>(result.servers.first().server)
    }

    @Test
    fun theJsonsOwnRulesAreKeptWhenTheUserAskedForThem() {
        val result = refresh(emptyList(), balancer("Auto"), alpha, beta, override = false)
        assertIs<Custom>(result.servers.first().server)
    }

    @Test
    fun aBalancerWithoutNamesOrWithAnUnknownStrategyStaysARawServer() {
        listOf(
            Custom("Auto", configJson = balancer("Auto").configJson.replace("\"skipi\"", "\"other\"")),
            balancer("Auto", strategy = """{"type":"fastest"}"""),
        ).forEach { server ->
            assertIs<Custom>(refresh(emptyList(), server, alpha, beta).servers.first().server)
        }
    }

    private fun refresh(
        stored: List<ProxyServerRow>,
        vararg incoming: ProxyServer<*>,
        selected: Int = -1,
        next: Int = 1,
        override: Boolean? = true,
    ) = reconcileSubscriptionServerCollection(
        servers = stored,
        updates = listOf(SubscriptionServerCollectionUpdate(groupId = 1, servers = incoming.toList(), autoOverrideRules = override)),
        nextServerId = next,
        selectedServerId = selected,
    )

    private fun ProxyServerCollectionResult.names() = servers.map { it.server.displayRemarks() }
    private fun ProxyServerCollectionResult.idOf(name: String) = servers.single { it.server.displayRemarks() == name }.id

    private fun raw(name: String) = Custom(
        remarks = name,
        configJson = """{"outbounds":[{"tag":"proxy","protocol":"vless","settings":{"address":"${name.lowercase()}.example","port":443}}]}""",
    )

    private fun balancer(name: String, strategy: String = leastLoad) = Custom(
        remarks = name,
        configJson = """
            {
              "skipi": {"members": {"m_b_2": "Beta", "m_a_1": "Alpha"}},
              "outbounds": [
                {"tag": "m_a_1", "protocol": "vless", "settings": {"address": "alpha.example", "port": 443}},
                {"tag": "m_b_2", "protocol": "vless", "settings": {"address": "beta.example", "port": 443}},
                {"tag": "direct", "protocol": "freedom"}
              ],
              "routing": {
                "domainStrategy": "IPIfNonMatch",
                "rules": [{"domain": ["domain:near.example"], "outboundTag": "direct"}, {"type": "field", "network": "tcp,udp", "balancerTag": "auto_x"}],
                "balancers": [{"tag": "auto_x", "selector": ["m_a_1", "m_b_2"], "fallbackTag": "m_a_1", "strategy": $strategy}]
              },
              "burstObservatory": {
                "subjectSelector": ["m_a_1", "m_b_2"],
                "pingConfig": {"destination": "https://check.example/", "interval": "1m", "timeout": "4s", "sampling": 4}
              }
            }
        """.trimIndent(),
    )
}

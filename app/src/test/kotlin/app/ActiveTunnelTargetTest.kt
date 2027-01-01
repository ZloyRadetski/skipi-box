// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app

import engine.stats.ProxyTrafficStatsRuntime
import engine.xray.XrayTags
import features.proxy.server.model.Custom
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.VLESS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ActiveTunnelTargetTest {
    @Test
    fun strategyGroup_displaysStartupFallbackBeforeTrafficObservation() {
        val state = AppState(
            selectedProxyServerId = 100,
            proxyServers = listOf(
                ProxyServerState(
                    id = 100,
                    server = StrategyGroup(
                        remarks = "Fast group",
                        proxyServerIds = listOf(200),
                    ),
                    groupId = 0,
                ),
                ProxyServerState(
                    id = 200,
                    server = VLESS(
                        remarks = "Node B",
                        id = "uuid",
                        server = "node.example",
                        port = "443",
                    ),
                    groupId = 0,
                ),
            ),
        )
        val runtime = ProxyTrafficStatsRuntime(
            serverName = "Fast group",
            finalOutboundTag = XrayTags.PROXY,
            selectedServerId = 100,
            startupStrategyMemberId = 200,
        )

        assertEquals(
            "Fast group \u2014 Node B",
            state.activeTunnelTargetDisplayName(
                runtime = runtime,
                activeOutboundTag = null,
                directName = "Direct",
                blockName = "Block",
            ),
        )
    }

    @Test
    fun aRawBalancerShowsTheMemberItsProviderNamed() {
        val state = AppState(
            selectedProxyServerId = 100,
            proxyServers = listOf(
                ProxyServerState(
                    id = 100,
                    server = Custom(remarks = "Auto", configJson = """{"skipi":{"members":{"auto_a_0":"Node A"}},"outbounds":[{}]}"""),
                    groupId = 0,
                ),
            ),
        )
        fun title(tag: String?) = state.activeTunnelTargetDisplayName(
            runtime = ProxyTrafficStatsRuntime(serverName = "Auto", finalOutboundTag = XrayTags.PROXY, selectedServerId = 100),
            activeOutboundTag = tag,
            directName = "Direct",
            blockName = "Block",
        )
        assertEquals("Auto \u2014 Node A", title("auto_a_0"))
        assertEquals("Auto", title("direct"))
        assertEquals("Auto", title(null))
    }

    /** The title applies the active profile to every server, so a ping result must not resolve it again. */
    @Test
    fun cachedTitleSurvivesPingResultsAndFollowsItsInputs() {
        val servers = listOf(
            ProxyServerState(id = 100, server = StrategyGroup(remarks = "Fast group", proxyServerIds = listOf(200)), groupId = 0),
            ProxyServerState(id = 200, server = VLESS(remarks = "Node B", id = "uuid", server = "node.example", port = "443"), groupId = 0),
        )
        val state = AppState(selectedProxyServerId = 100, proxyServers = servers)
        val runtime = ProxyTrafficStatsRuntime(
            serverName = "Fast group",
            finalOutboundTag = XrayTags.PROXY,
            selectedServerId = 100,
            startupStrategyMemberId = 200,
        )
        val cache = ActiveTunnelTitleCache()
        fun title(of: AppState, directName: String = "Direct") =
            cache.title(of, runtime, activeOutboundTag = null, directName = directName, blockName = "Block")

        val first = title(state)
        val pinged = state.copy(proxyServers = servers.map { it.copy(latency = "42 ms") }, proxyRunning = true)

        assertSame(first, title(pinged))

        val renamed = pinged.copy(
            proxyServers = listOf(
                pinged.proxyServers[0],
                pinged.proxyServers[1].copy(server = VLESS(remarks = "Node C", id = "uuid", server = "node.example", port = "443")),
            ),
        )
        assertEquals("Fast group \u2014 Node C", title(renamed))
        assertEquals("Fast group", title(renamed.copy(proxyServers = renamed.proxyServers.take(1))))
    }
}

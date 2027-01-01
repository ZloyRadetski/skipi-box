// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import app.AppState
import app.ProxyServerState
import features.proxy.server.model.GroupRouting
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.StrategyGroupConstants
import features.proxy.server.model.VLESS
import features.routing.model.RouteRule
import org.junit.Assert.assertEquals
import org.junit.Test

class GroupProvidedRoutingTest {
    private val group = ProxyServerState(
        30,
        StrategyGroup(
            remarks = "Auto",
            strategy = StrategyGroupConstants.TYPE_LEAST_PING,
            proxyServerIds = listOf(10, 20),
            sourceRouting = GroupRouting(2, listOf(RouteRule(id = 1, domain = listOf("domain:near.example"), outboundTag = "direct"))),
        ),
        groupId = 3,
    )

    private fun config(state: AppState.() -> AppState = { this }): Pair<Boolean, Boolean> {
        val appState = AppState(
            selectedProxyServerId = 30,
            routeRules = emptyList(),
            proxyServers = listOf(
                ProxyServerState(10, VLESS(remarks = "A", id = "a", server = "a.example", port = "443"), groupId = 3),
                ProxyServerState(20, VLESS(remarks = "B", id = "b", server = "b.example", port = "443"), groupId = 3),
                group,
            ),
        ).state()
        val json = XrayConfigFactory.buildXrayConfig(
            XrayConfigRequest(appState = appState, selectedServer = group, inbounds = emptyList(), coreLogPaths = XrayCoreLogPaths("", "")),
        )
        return ("near.example" in json) to ("IPOnDemand" in json)
    }

    @Test
    fun aGroupBringsItsOwnRulesUntilTheAppHasSome() {
        assertEquals(true to true, config())
        assertEquals(false to false, config { copy(routeRules = listOf(RouteRule(id = 5, domain = listOf("domain:mine.example"), outboundTag = "direct"))) })
        assertEquals(false to true, config { copy(enableStrictFullTunnel = true) })
    }
}

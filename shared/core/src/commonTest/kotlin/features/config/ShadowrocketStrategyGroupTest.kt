// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import features.proxy.server.model.Custom
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.StrategyGroupConstants
import features.proxy.server.model.StrategyGroupDisplayMode
import kotlin.test.Test
import kotlin.test.assertEquals

class ShadowrocketStrategyGroupTest {
    @Test
    fun rendersPortableGroupLineFromEditableStrategy() {
        val strategy = StrategyGroup(
            remarks = "Fastest",
            strategy = StrategyGroupConstants.TYPE_FALLBACK,
            proxyServerIds = listOf(10, 20, 30),
            probeUrl = "https://probe.example/204",
            probeInterval = "2m",
            probeTimeout = "7s",
            displayMode = StrategyGroupDisplayMode.ACTIVE_CONFIG,
            enableBurstProbe = true,
        )

        assertEquals(
            "Fastest = fallback, Node A, Node B, url=https://probe.example/204, interval=120, timeout=7, " +
                "skipi-display=active_config, skipi-burst-probe=true",
            strategy.toShadowrocketLine(
                listOf(
                    ProxyGroupServerChoice(10, "Node A"),
                    ProxyGroupServerChoice(20, "Node B"),
                ),
            ),
        )
    }

    @Test
    fun convertsParsedGroupToEditableStrategyWithoutLosingExtensions() {
        val parsed = ShadowrocketPolicyGroup(
            lineNumber = 4,
            name = "Reliable",
            type = "round-robin",
            members = listOf("Node A", "missing", "node b"),
            url = "https://probe.example/204",
            intervalSeconds = 30,
            timeoutSeconds = 8,
            displayMode = StrategyGroupDisplayMode.ALWAYS,
            enableBurstProbe = false,
        )

        val editable = parsed.toEditableStrategyGroup(
            trafficConfigId = 7,
            serverChoices = listOf(
                ProxyGroupServerChoice(10, "Node A"),
                ProxyGroupServerChoice(20, "Node B"),
            ),
        )

        assertEquals(StrategyGroupConstants.TYPE_ROUND_ROBIN, editable.strategy)
        assertEquals(listOf(10, 20), editable.proxyServerIds)
        assertEquals(7, editable.sourceTrafficConfigId)
        assertEquals("Reliable", editable.sourcePolicyGroupName)
        assertEquals("30s", editable.probeInterval)
        assertEquals("8s", editable.probeTimeout)
        assertEquals("https://probe.example/204", editable.probeUrl)
        assertEquals(StrategyGroupDisplayMode.ALWAYS, editable.displayMode)
        assertEquals(false, editable.enableBurstProbe)
    }

    @Test
    fun aProfileGroupWithoutAnIntervalProbesEveryFifteenSecondsLikeAGroupMadeInTheApp() {
        val parsed = ShadowrocketPolicyGroup(lineNumber = 1, name = "Auto", type = "url-test", members = listOf("Node A"))

        val editable = parsed.toEditableStrategyGroup(trafficConfigId = 1, serverChoices = emptyList())

        assertEquals("15s", editable.probeInterval)
    }

    @Test
    fun duplicateIdsAndNamesResolveToTheFirstChoice() {
        val choices = listOf(
            ProxyGroupServerChoice(10, "Node A"),
            ProxyGroupServerChoice(20, "node a"),
            ProxyGroupServerChoice(10, "Renamed"),
        )

        val line = StrategyGroup(remarks = "Group", proxyServerIds = listOf(10)).toShadowrocketLine(choices)
        val editable = ShadowrocketPolicyGroup(lineNumber = 1, name = "Group", type = "select", members = listOf("NODE A"))
            .toEditableStrategyGroup(trafficConfigId = 1, serverChoices = choices)

        assertEquals("Group = select, Node A, skipi-display=always, skipi-burst-probe=false", line)
        assertEquals(listOf(10), editable.proxyServerIds)
    }

    @Test
    fun resolvesTwoHundredRawJsonServerChoices() {
        val servers = (1..200).map { id ->
            TrafficConfigProxyGroupServerInput(
                id,
                Custom(
                    remarks = "Node $id",
                    configJson = """{"outbounds":[{"tag":"proxy","protocol":"vless","settings":{"address":"n$id.example.com","port":443}}]}""",
                ),
            )
        }
        val choices = trafficConfigProxyGroupServerChoices(servers)

        val editable = ShadowrocketPolicyGroup(
            lineNumber = 1,
            name = "All",
            type = "select",
            members = (200 downTo 1).map { id -> "node $id" },
        ).toEditableStrategyGroup(trafficConfigId = 1, serverChoices = choices)

        assertEquals((200 downTo 1).toList(), editable.proxyServerIds)
    }
}

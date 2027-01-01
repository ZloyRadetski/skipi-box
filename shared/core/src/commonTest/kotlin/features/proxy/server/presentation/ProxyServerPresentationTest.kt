// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.presentation

import features.proxy.server.model.ChainProxy
import features.proxy.server.model.Custom
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.StrategyGroupConstants
import kotlin.test.Test
import kotlin.test.assertEquals

class ProxyServerPresentationTest {
    private val labels = ProxyServerPresentationLabels(
        unknownGroupName = "Unknown",
        allGroupsName = "All groups",
        selectName = "Select",
        leastPingName = "Least ping",
        leastLoadName = "Least load",
        randomName = "Random",
        roundRobinName = "Round robin",
        strategyGroupSummaryTemplate = "{strategy} · {group}",
        strategyGroupSummaryWithFilterTemplate = "{strategy} · {group} · Filter: {filter}",
        chainProxySummaryTemplate = "{count} hops",
    )

    @Test
    fun selectStrategyUsesTheActiveMemberAndExplicitMemberCount() {
        val member = ProxyServerPresentationNode(
            id = 7,
            groupId = 5,
            server = Custom(remarks = "🇫🇮 Helsinki"),
        )
        val strategy = ProxyServerPresentationNode(
            id = 8,
            groupId = 5,
            server = StrategyGroup(
                remarks = "Fast route",
                strategy = StrategyGroupConstants.TYPE_SELECT,
                proxyServerIds = listOf(7),
                selectedMemberId = 7,
            ),
        )

        val text = ProxyServerPresentationFormatter(emptyMap(), labels)
            .displayOf(strategy, listOf(member, strategy))

        assertEquals("Fast route", text.title)
        assertEquals("Select: 🇫🇮 Helsinki (1)", text.summary)
        assertEquals("Strategy", text.protocol)
    }

    @Test
    fun selectStrategyDoesNotPresentTheFirstConfiguredMemberAsActive() {
        val member = ProxyServerPresentationNode(
            id = 7,
            groupId = 5,
            server = Custom(remarks = "🇫🇮 Helsinki"),
        )
        val strategy = ProxyServerPresentationNode(
            id = 8,
            groupId = 5,
            server = StrategyGroup(
                remarks = "Fast route",
                strategy = StrategyGroupConstants.TYPE_SELECT,
                proxyServerIds = listOf(7),
            ),
        )

        val text = ProxyServerPresentationFormatter(emptyMap(), labels)
            .displayOf(strategy, listOf(member, strategy))

        assertEquals("Select (1)", text.summary)
    }

    @Test
    fun anAutomaticGroupOfPickedServersCountsThemInsteadOfNamingAllGroups() {
        fun summary(group: StrategyGroup) = ProxyServerPresentationFormatter(emptyMap(), labels)
            .displayOf(ProxyServerPresentationNode(id = 8, groupId = 5, server = group), emptyList()).summary

        val picked = StrategyGroup(strategy = StrategyGroupConstants.TYPE_LEAST_LOAD, proxyServerIds = listOf(1, 2, 3))
        assertEquals("Least load (3)", summary(picked))
        assertEquals("Least load · All groups · Filter: fast", summary(picked.copy(filter = "fast")))
        assertEquals("Least load · All groups", summary(picked.copy(proxyServerIds = emptyList())))
    }

    @Test
    fun automaticStrategyIncludesLocalizedSourceAndFilterAndChainUsesMemberNames() {
        val helsinki = ProxyServerPresentationNode(
            id = 7,
            groupId = 5,
            server = Custom(remarks = "🇫🇮 Helsinki"),
        )
        val london = ProxyServerPresentationNode(
            id = 9,
            groupId = 6,
            server = Custom(remarks = "London"),
        )
        val strategy = ProxyServerPresentationNode(
            id = 8,
            groupId = 5,
            server = StrategyGroup(
                remarks = "Fast route",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                subscriptionGroupId = 6,
                filter = "tag:fast",
            ),
        )
        val chain = ProxyServerPresentationNode(
            id = 10,
            groupId = 5,
            server = ChainProxy(remarks = "Chain", proxyServerIds = listOf(7, 9)),
        )
        val formatter = ProxyServerPresentationFormatter(mapOf(6 to "Work"), labels)
        val servers = listOf(helsinki, london, strategy, chain)

        assertEquals("Least ping · Work · Filter: tag:fast", formatter.displayOf(strategy, servers).summary)
        assertEquals("🇫🇮 Helsinki -> London", formatter.displayOf(chain, servers).summary)
    }

    @Test
    fun chainFallsBackToTheLocalizedCountWhenMembersAreUnavailable() {
        val chain = ProxyServerPresentationNode(
            id = 1,
            groupId = 1,
            server = ChainProxy(remarks = "Fallback chain", proxyServerIds = listOf(90, 91)),
        )

        val text = ProxyServerPresentationFormatter(emptyMap(), labels).displayOf(chain, listOf(chain))

        assertEquals("2 hops", text.summary)
    }

    @Test
    fun presentationTitleSeparatesFlagsWithoutDestroyingFlagOnlyNames() {
        assertEquals(
            ProxyServerPresentationTitle(flag = "🇳🇱", title = "Amsterdam"),
            "  🇳🇱 Amsterdam".toProxyServerPresentationTitle(),
        )
        assertEquals(
            ProxyServerPresentationTitle(flag = "🇫🇮", title = "🇫🇮"),
            "🇫🇮".toProxyServerPresentationTitle(),
        )
        assertEquals(
            ProxyServerPresentationTitle(flag = "⚡", title = "Fast route"),
            "⚡ Fast route".toProxyServerPresentationTitle(),
        )
        assertEquals(
            ProxyServerPresentationTitle(flag = null, title = "Untitled"),
            "  ".toProxyServerPresentationTitle(emptyTitle = "Untitled"),
        )
    }

    @Test
    fun selectStrategyCountsPickedWholeGroupAndFilteredMembersOnce() {
        val nodes = listOf(
            ProxyServerPresentationNode(1, 5, Custom(remarks = "Fast one")),
            ProxyServerPresentationNode(2, 5, Custom(remarks = "Slow two")),
            ProxyServerPresentationNode(3, 6, Custom(remarks = "Fast three")),
            ProxyServerPresentationNode(4, 7, Custom(remarks = "fast four")),
        )
        val group = ProxyServerPresentationNode(
            id = 9,
            groupId = 1,
            server = StrategyGroup(
                strategy = StrategyGroupConstants.TYPE_SELECT,
                proxyServerIds = listOf(1, 99),
                wholeGroupIds = listOf(5),
                filter = "Fast",
            ),
        )

        val text = ProxyServerPresentationFormatter(emptyMap(), labels).displayOf(group, nodes + group)

        // Picked 1 and the missing 99, the whole group 5 (1, 2) and the case-sensitive filter (1, 3).
        assertEquals("Select (4)", text.summary)
    }
}

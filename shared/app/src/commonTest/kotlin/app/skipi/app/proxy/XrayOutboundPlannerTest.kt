// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.proxy

import app.ProxyServerLatencyTesting
import engine.xray.XrayOutboundPlan
import engine.xray.XrayRouteTargetKind
import engine.xray.buildXrayObservatory
import features.config.ShadowrocketPolicyGroup
import features.config.ShadowrocketPolicyGroupTagPrefix
import features.proxy.server.model.AmneziaWg
import features.proxy.server.model.ChainProxy
import features.proxy.server.model.Custom
import features.proxy.server.model.LeastLoadSettings
import features.proxy.server.model.NaiveProxy
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.StrategyGroupConstants
import features.proxy.server.model.VLESS
import features.routing.model.RouteRule
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Shared behavior fixtures copied from observable Android planner results. */
class XrayOutboundPlannerTest {

    @Test
    fun selectedAndReferencedOutboundsKeepAndroidOrderAndFixedTargets() {
        val selected = node(10, "Selected", "selected.example")
        val defaultTarget = node(30, "Default", "default.example")
        val enabledTarget = node(20, "Enabled", "enabled.example")
        val disabledTarget = node(40, "Disabled", "disabled.example")

        val plan = XrayOutboundPlanner.plan(
            input(
                selected = selected,
                servers = listOf(selected, defaultTarget, enabledTarget, disabledTarget),
                routeRules = listOf(
                    RouteRule(outboundTag = "20"),
                    RouteRule(outboundTag = "40", enabled = false),
                ),
                defaultRouteOutboundTag = "30",
                enableLocalDns = true,
                enableFragment = true,
            ),
        )

        assertEquals(listOf("proxy", "30", "20"), plan.proxyOutbounds.map { it.tag })
        assertEquals(
            listOf("selected.example", "default.example", "enabled.example"),
            plan.dnsHostServers,
        )
        assertEquals(
            listOf("proxy", "30", "20", "direct", "block", "dns-out", "fragment"),
            plan.routeTargets.keys.toList(),
        )
        assertFalse(plan.proxyOutbounds.any { it.tag == "40" })

        val withoutOptionalTargets = XrayOutboundPlanner.plan(
            input(
                selected = selected,
                servers = listOf(selected),
                defaultRouteOutboundTag = "proxy",
                enableLocalDns = false,
                enableFragment = false,
            ),
        )
        assertEquals(listOf("proxy", "direct", "block"), withoutOptionalTargets.routeTargets.keys.toList())
    }

    @Test
    fun chainReversesUsableMembersAndAssignsDialerTagsWithoutFragment() {
        val hop1 = node(1, "Hop 1", "hop1.example")
        val nestedChain = record(2, ChainProxy(remarks = "Nested", proxyServerIds = listOf(1, 5)))
        val custom = record(3, Custom(remarks = "Custom", configJson = "{\"outbounds\":[]}"))
        val hop4 = node(4, "Hop 4", "hop4.example")
        val hop5 = node(5, "Hop 5", "hop5.example")
        val selected = record(99, ChainProxy(remarks = "Three hop", proxyServerIds = listOf(1, 2, 3, 4, 5)))

        val plan = XrayOutboundPlanner.plan(
            input(selected, listOf(selected, hop1, nestedChain, custom, hop4, hop5), enableFragment = true),
        )

        assertEquals(listOf("proxy", "proxy-chain-1", "proxy-chain-2"), plan.proxyOutbounds.map { it.tag })
        assertEquals(listOf("Hop 5", "Hop 4", "Hop 1"), plan.proxyOutbounds.map { it.server?.getInfo()?.remarks })
        assertEquals(
            listOf("proxy-chain-1", "proxy-chain-2", null),
            plan.proxyOutbounds.map { it.dialerProxyTag },
        )
        assertTrue(plan.proxyOutbounds.all { !it.allowFragment })
        assertEquals(listOf("hop5.example", "hop4.example", "hop1.example"), plan.dnsHostServers)
        assertEquals(XrayRouteTargetKind.Outbound, plan.routeTargets.getValue("proxy").kind)
    }

    @Test
    fun chainRejectsFewerThanTwoUsableMembers() {
        val onlyUsable = node(1, "Only usable", "only.example")
        val selected = record(99, ChainProxy(remarks = "Incomplete", proxyServerIds = listOf(1, 3, 404)))
        val custom = record(3, Custom(remarks = "Filtered custom", configJson = "{\"outbounds\":[]}"))

        val error = assertFailsWith<IllegalStateException> {
            XrayOutboundPlanner.plan(input(selected, listOf(selected, onlyUsable, custom)))
        }

        assertTrue(error.message.orEmpty().contains("at least two available proxy servers"))
    }

    @Test
    fun chainWithAMissingMemberIsRefusedInsteadOfShortened() {
        val hop1 = node(1, "Hop 1", "hop1.example")
        val hop3 = node(3, "Hop 3", "hop3.example")
        val selected = record(99, ChainProxy(remarks = "Broken", proxyServerIds = listOf(1, 404, 3)))

        val error = assertFailsWith<IllegalStateException> {
            XrayOutboundPlanner.plan(input(selected, listOf(selected, hop1, hop3)))
        }

        assertEquals("Proxy chain 'Broken' has a proxy server that no longer exists", error.message)
    }

    @Test
    fun strategyGroupWithoutAvailableMembersFailsClearly() {
        val selected = record(
            100,
            StrategyGroup(
                remarks = "Empty",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = emptyList(),
            ),
        )

        val error = assertFailsWith<IllegalStateException> {
            XrayOutboundPlanner.plan(input(selected, listOf(selected)))
        }

        assertTrue(error.message.orEmpty().contains("has no available proxy servers"))
    }

    @Test
    fun shadowrocketAliasWithoutAvailableMembersIsSkipped() {
        val selected = node(1, "Selected", "selected.example")
        val group = ShadowrocketPolicyGroup(
            lineNumber = 1,
            name = "Missing",
            type = "url-test",
            members = listOf("No matching server"),
        )

        val plan = XrayOutboundPlanner.plan(
            input(
                selected = selected,
                servers = listOf(selected),
                routeRules = listOf(RouteRule(outboundTag = group.outboundTag, enabled = false)),
                groups = listOf(group),
            ),
        )

        assertEquals(listOf("proxy"), plan.proxyOutbounds.map { it.tag })
        assertFalse(plan.routeTargets.containsKey(group.outboundTag))
        assertFalse(plan.balancers.any { it.tag == group.outboundTag })
    }

    @Test
    fun anEnabledShadowrocketGroupWithoutUsableMembersFailsNamingTheGroup() {
        val selected = node(1, "Selected", "selected.example")
        val group = ShadowrocketPolicyGroup(
            lineNumber = 1,
            name = "Missing",
            type = "url-test",
            members = listOf("No matching server"),
        )

        val failure = assertFailsWith<IllegalStateException> {
            XrayOutboundPlanner.plan(
                input(
                    selected = selected,
                    servers = listOf(selected),
                    routeRules = listOf(RouteRule(outboundTag = group.outboundTag)),
                    groups = listOf(group),
                ),
            )
        }

        assertTrue("'Missing'" in failure.message.orEmpty(), failure.message)
    }

    @Test
    fun customOutboundSelectsProxyAndContributesHostsOnlyWhenOverrideIsEnabled() {
        val selected = record(
            70,
            Custom(
                remarks = "Raw",
                overrideInboundAndDns = true,
                configJson = """
                    {"outbounds":[
                      {"tag":"direct","protocol":"freedom","settings":{"address":"direct.example","port":443}},
                      {"tag":"backup","protocol":"vmess","settings":{"vnext":[{"address":"backup.example","port":443}]}},
                      {"tag":"proxy","protocol":"vless","settings":{"vnext":[{"address":"primary.example","port":443}]}}
                    ]}
                """.trimIndent(),
            ),
        )

        val plan = XrayOutboundPlanner.plan(input(selected, listOf(selected)))
        val outbound = plan.proxyOutbounds.single()

        assertEquals("proxy", outbound.tag)
        assertNull(outbound.server)
        assertEquals("vless", outbound.customOutbound?.get("protocol")?.jsonPrimitive?.content)
        assertEquals(listOf("backup.example", "primary.example"), plan.dnsHostServers)

        val withoutOverride = selected.copy(
            server = (selected.server as Custom).copy(overrideInboundAndDns = false),
        )
        val noOverridePlan = XrayOutboundPlanner.plan(input(withoutOverride, listOf(withoutOverride)))
        assertTrue(noOverridePlan.dnsHostServers.isEmpty())
    }

    @Test
    fun customOutboundWithoutAProxyCandidateFailsClearly() {
        val selected = record(
            71,
            Custom(
                remarks = "Direct only",
                configJson = """{"outbounds":[{"tag":"direct","protocol":"freedom"}]}""",
            ),
        )

        val error = assertFailsWith<IllegalStateException> {
            XrayOutboundPlanner.plan(input(selected, listOf(selected)))
        }

        assertTrue(error.message.orEmpty().contains("has no usable proxy outbound"))
    }

    @Test
    fun selectGroupUsesSelectedMemberAndFallsBackToFirstConfiguredMember() {
        val first = node(10, "First", "first.example")
        val second = node(20, "Second", "second.example")
        val selectedGroup = record(
            100,
            StrategyGroup(
                remarks = "Select",
                strategy = StrategyGroupConstants.TYPE_SELECT,
                proxyServerIds = listOf(10, 20),
                selectedMemberId = 20,
            ),
        )
        val withSelectedMember = XrayOutboundPlanner.plan(
            input(selectedGroup, listOf(first, second, selectedGroup)),
        )
        assertEquals(listOf("proxy"), withSelectedMember.proxyOutbounds.map { it.tag })
        assertEquals("Second", withSelectedMember.proxyOutbounds.single().server?.getInfo()?.remarks)
        assertTrue(withSelectedMember.balancers.isEmpty())

        val missingSelection = selectedGroup.copy(
            server = (selectedGroup.server as StrategyGroup).copy(selectedMemberId = 999),
        )
        val firstFallback = XrayOutboundPlanner.plan(
            input(missingSelection, listOf(first, second, missingSelection)),
        )
        assertEquals("First", firstFallback.proxyOutbounds.single().server?.getInfo()?.remarks)
    }

    @Test
    fun filteredStrategyGroupRebindsDuplicateIdToFirstSourceRecord() {
        val selected = node(1, "Selected", "selected.example")
        val firstSourceRecord = node(10, "Earlier source row", "earlier.example")
        val laterMatchingRecord = node(10, "Filter candidate", "later.example", latency = "20ms").copy(groupId = 2)
        val selectedGroup = record(
            100,
            StrategyGroup(
                remarks = "Filtered",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                subscriptionGroupId = 2,
                filter = "Filter candidate",
            ),
        )

        val plan = XrayOutboundPlanner.plan(
            input(
                selected = selected,
                servers = listOf(selected, firstSourceRecord, laterMatchingRecord, selectedGroup),
                routeRules = listOf(RouteRule(outboundTag = "100")),
            ),
        )

        assertEquals(
            "Earlier source row",
            plan.proxyOutbounds.single { it.tag == "100-policy-10" }.server?.getInfo()?.remarks,
        )
        assertEquals(listOf("selected.example", "earlier.example"), plan.dnsHostServers)
    }

    @Test
    fun automaticGroupsKeepSelectedFallbackThenChooseLatencyAndFirstProbeSettings() {
        val selected = node(1, "Selected", "selected.example")
        val slowerSelected = node(10, "Slower selected", "slow.example", latency = "120ms")
        val faster = node(20, "Faster", "fast.example", latency = "20ms")
        val failed = node(30, "Failed", "failed.example", latency = "Timeout")
        val fallbackGroup = record(
            100,
            StrategyGroup(
                remarks = "Fallback",
                strategy = StrategyGroupConstants.TYPE_FALLBACK,
                proxyServerIds = listOf(10, 20),
                selectedMemberId = 10,
                probeUrl = "https://first.example/check",
                probeInterval = "15s",
                probeTimeout = "3s",
            ),
        )
        val latencyGroup = record(
            200,
            StrategyGroup(
                remarks = "Least ping",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = listOf(30, 20),
                probeUrl = "https://later.example/check",
                probeInterval = "40s",
                probeTimeout = "8s",
            ),
        )

        val plan = XrayOutboundPlanner.plan(
            input(
                selected = selected,
                servers = listOf(selected, fallbackGroup, latencyGroup, slowerSelected, faster, failed),
                routeRules = listOf(RouteRule(outboundTag = "100"), RouteRule(outboundTag = "200")),
            ),
        )

        assertEquals(
            listOf("proxy", "100-policy-10", "100-policy-20", "200-policy-30", "200-policy-20"),
            plan.proxyOutbounds.map { it.tag },
        )
        assertEquals(listOf("100-policy-10", "200-policy-20"), plan.balancers.map { it.fallbackTag })
        assertEquals(listOf("leastPing", "leastPing"), plan.balancers.map { it.strategy })
        assertEquals(listOf("100-policy-", "200-policy-"), plan.observatorySelectors)
        assertEquals("https://first.example/check", plan.observatoryProbeUrl)
        assertEquals("15s", plan.observatoryProbeInterval)
        assertEquals("3s", plan.observatoryProbeTimeout)

        val rendered = assertNotNull(
            buildXrayObservatory(
                selectors = plan.observatorySelectors,
                probeUrl = plan.observatoryProbeUrl,
                probeInterval = plan.observatoryProbeInterval,
                probeTimeout = plan.observatoryProbeTimeout,
            ),
        )
        assertEquals("true", rendered["enableConcurrency"]?.jsonPrimitive?.content)
        assertEquals(
            listOf("100-policy-", "200-policy-"),
            rendered["subjectSelector"]?.let { value ->
                (value as kotlinx.serialization.json.JsonArray).map { it.jsonPrimitive.content }
            },
        )
    }

    @Test
    fun theShortestProbeIntervalOfAllGroupsDrivesTheSharedObservatory() {
        val selected = node(1, "Selected", "selected.example")
        val a = node(10, "A", "a.example")
        val b = node(20, "B", "b.example")
        fun group(id: Int, interval: String) = record(
            id,
            StrategyGroup(
                remarks = "G$id",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = listOf(10, 20),
                probeInterval = interval,
            ),
        )

        fun planWith(first: String, second: String) = XrayOutboundPlanner.plan(
            input(
                selected = selected,
                servers = listOf(selected, group(100, first), group(200, second), a, b),
                routeRules = listOf(RouteRule(outboundTag = "100"), RouteRule(outboundTag = "200")),
            ),
        ).observatoryProbeInterval

        // One observatory serves every group: a slow group listed first must not slow a fast one down.
        assertEquals("15s", planWith("1m", "15s"))
        assertEquals("15s", planWith("15s", "1m"))
        assertEquals("90s", planWith("2m", "90s"))
        assertEquals("30s", planWith("1m", "30s"))
        assertEquals("1m", planWith("1m", "2m"))
    }

    @Test
    fun anUnreadableIntervalDoesNotReplaceAValidOne() {
        val selected = node(1, "Selected", "selected.example")
        val a = node(10, "A", "a.example")
        val group = record(
            100,
            StrategyGroup(
                remarks = "G",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = listOf(10),
                probeInterval = "soon",
            ),
        )
        val other = record(
            200,
            StrategyGroup(
                remarks = "H",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = listOf(10),
                probeInterval = "20s",
            ),
        )
        val plan = XrayOutboundPlanner.plan(
            input(
                selected = selected,
                servers = listOf(selected, group, other, a),
                routeRules = listOf(RouteRule(outboundTag = "100"), RouteRule(outboundTag = "200")),
            ),
        )
        assertEquals("20s", plan.observatoryProbeInterval)
    }

    @Test
    fun disabledShadowrocketRouteStillPlansItsMatchingStrategyAlias() {
        val selected = node(1, "Selected", "selected.example")
        val first = node(10, "Node 10", "node10.example")
        val second = node(20, "Node 20", "node20.example")
        val strategy = record(
            100,
            StrategyGroup(
                remarks = "Auto",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = listOf(20, 10),
                selectedMemberId = 10,
                sourceTrafficConfigId = 7,
                sourcePolicyGroupName = "aUtO",
                probeUrl = "https://strategy.example/check",
                probeInterval = "33s",
                probeTimeout = "7s",
            ),
        )
        val group = ShadowrocketPolicyGroup(
            lineNumber = 1,
            name = "Auto",
            type = "url-test",
            members = listOf("Node 10"),
            url = "https://profile.example/check",
            intervalSeconds = 5,
            timeoutSeconds = 9,
        )

        val plan = XrayOutboundPlanner.plan(
            input(
                selected = selected,
                servers = listOf(selected, first, second, strategy),
                routeRules = listOf(RouteRule(outboundTag = group.outboundTag, enabled = false)),
                groups = listOf(group),
                trafficConfigContentById = mapOf(7 to "[Proxy Group]\nAuto = url-test, Node 10"),
                subscriptionPingUrl = "https://subscription.example/check",
            ),
        )

        val groupTag = ShadowrocketPolicyGroupTagPrefix + "Auto"
        assertEquals(listOf("proxy", "$groupTag-policy-20", "$groupTag-policy-10"), plan.proxyOutbounds.map { it.tag })
        assertEquals(groupTag, plan.balancers.single().tag)
        assertEquals("$groupTag-policy-10", plan.balancers.single().fallbackTag)
        assertEquals(XrayRouteTargetKind.Balancer, plan.routeTargets.getValue(groupTag).kind)
        assertEquals("https://strategy.example/check", plan.observatoryProbeUrl)
        assertEquals("33s", plan.observatoryProbeInterval)
        assertEquals("7s", plan.observatoryProbeTimeout)
        assertTrue(plan.observatorySelectors.contains("$groupTag-policy-"))
    }

    @Test
    fun aLatencyBalancerProbesOnlyTheBestMembersSoAHugeSubscriptionDoesNotStormTheProbe() {
        val selected = node(1, "Selected", "selected.example")
        // Latencies 300 down to 1: the lowest ids are the slowest.
        val members = (10..49).map { id -> node(id, "N$id", "n$id.example", latency = "${500 - id}ms") }
        val dead = node(60, "Dead", "dead.example", latency = "Timeout")
        val group = record(
            100,
            StrategyGroup(
                remarks = "Auto",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = (members + dead).map { it.id },
            ),
        )

        val plan = XrayOutboundPlanner.plan(
            input(selected, listOf(selected, group) + members + dead, listOf(RouteRule(outboundTag = "100"))),
        )

        val memberTags = plan.proxyOutbounds.map { it.tag }.filter { it.startsWith("100-policy-") }
        assertEquals(BalancerProbeMemberLimit, memberTags.size)
        // The fastest known members win: ids 49 down to 34.
        assertEquals((34..49).map { "100-policy-$it" }.toSet(), memberTags.toSet())
        assertEquals("100-policy-49", plan.balancers.single().fallbackTag)
    }

    @Test
    fun theMemberTheUserChoseStaysInACappedBalancerEvenWhenItIsSlow() {
        val selected = node(1, "Selected", "selected.example")
        val members = (10..49).map { id -> node(id, "N$id", "n$id.example", latency = "${500 - id}ms") }
        val group = record(
            100,
            StrategyGroup(
                remarks = "Auto",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = members.map { it.id },
                selectedMemberId = 10,
            ),
        )

        val plan = XrayOutboundPlanner.plan(
            input(selected, listOf(selected, group) + members, listOf(RouteRule(outboundTag = "100"))),
        )

        val memberTags = plan.proxyOutbounds.map { it.tag }.filter { it.startsWith("100-policy-") }
        assertEquals(BalancerProbeMemberLimit, memberTags.size)
        assertTrue("100-policy-10" in memberTags)
        assertEquals("100-policy-10", plan.balancers.single().fallbackTag)
    }

    @Test
    fun spreadingBalancersKeepEveryMember() {
        val selected = node(1, "Selected", "selected.example")
        val members = (10..49).map { id -> node(id, "N$id", "n$id.example", latency = "${id}ms") }
        val group = record(
            100,
            StrategyGroup(
                remarks = "Spread",
                strategy = StrategyGroupConstants.TYPE_ROUND_ROBIN,
                proxyServerIds = members.map { it.id },
            ),
        )

        val plan = XrayOutboundPlanner.plan(
            input(selected, listOf(selected, group) + members, listOf(RouteRule(outboundTag = "100"))),
        )

        assertEquals(members.size, plan.proxyOutbounds.count { it.tag.startsWith("100-policy-") })
    }

    @Test
    fun aBalancerWithoutAnIntervalProbesEveryFifteenSecondsSoADeadMemberIsFoundQuickly() {
        val selected = node(1, "Selected", "selected.example")
        val a = node(10, "A", "a.example")
        val b = node(20, "B", "b.example")
        val group = record(
            100,
            StrategyGroup(
                remarks = "Auto",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = listOf(10, 20),
                probeInterval = "",
            ),
        )

        val plan = XrayOutboundPlanner.plan(
            input(selected, listOf(selected, group, a, b), listOf(RouteRule(outboundTag = "100"))),
        )

        assertEquals("15s", plan.observatoryProbeInterval)
    }

    @Test
    fun aCappedBalancerTakesNeverMeasuredMembersBeforeTheOnesThatFailed() {
        val selected = node(1, "Selected", "selected.example")
        // Group order: 20 failed members, then 10 never measured ones, then one still being measured.
        val failed = (10..29).map { id -> node(id, "F$id", "f$id.example", latency = if (id % 2 == 0) "Timeout" else "Ошибка") }
        val unknown = (30..39).map { id -> node(id, "U$id", "u$id.example") }
        val testing = node(40, "T", "t.example", latency = ProxyServerLatencyTesting)
        val measured = node(41, "M", "m.example", latency = "900 ms")
        val members = failed + unknown + testing + measured
        val group = record(
            100,
            StrategyGroup(
                remarks = "Auto",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = members.map { it.id },
            ),
        )

        val plan = XrayOutboundPlanner.plan(
            input(selected, listOf(selected, group) + members, listOf(RouteRule(outboundTag = "100"))),
        )

        val memberTags = plan.proxyOutbounds.map { it.tag }.filter { it.startsWith("100-policy-") }
        // 1 measured, 11 unknown, then only 4 failed ones fill the rest.
        assertEquals((listOf(41) + (30..40) + (10..13)).map { "100-policy-$it" }, memberTags)
    }

    @Test
    fun aBalancerNeverFallsBackToAFailedMemberWhileAnUntestedOneExists() {
        val selected = node(1, "Selected", "selected.example")
        val dead = node(10, "Dead", "dead.example", latency = "Timeout")
        val unknown = node(20, "Unknown", "unknown.example")
        val group = record(
            100,
            StrategyGroup(
                remarks = "Auto",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = listOf(10, 20),
            ),
        )

        val plan = XrayOutboundPlanner.plan(
            input(selected, listOf(selected, group, dead, unknown), listOf(RouteRule(outboundTag = "100"))),
        )

        assertEquals("100-policy-20", plan.balancers.single().fallbackTag)
    }

    @Test
    fun aCappedOrderedFallbackStillFallsBackToItsFirstMember() {
        val selected = node(1, "Selected", "selected.example")
        // The first member is the slowest of 40.
        val members = (10..49).map { id -> node(id, "N$id", "n$id.example", latency = "${500 - id}ms") }
        val group = record(
            100,
            StrategyGroup(
                remarks = "Ordered",
                strategy = StrategyGroupConstants.TYPE_FALLBACK,
                proxyServerIds = members.map { it.id },
            ),
        )

        val plan = XrayOutboundPlanner.plan(
            input(selected, listOf(selected, group) + members, listOf(RouteRule(outboundTag = "100"))),
        )

        val memberTags = plan.proxyOutbounds.map { it.tag }.filter { it.startsWith("100-policy-") }
        assertEquals(BalancerProbeMemberLimit, memberTags.size)
        assertEquals("100-policy-10", plan.balancers.single().fallbackTag)
        assertTrue("100-policy-10" in memberTags)
    }

    @Test
    fun aRuleNamingTheSelectedBalancerReusesItInsteadOfProbingEveryMemberTwice() {
        val a = node(10, "A", "a.example")
        val b = node(20, "B", "b.example")
        val group = record(
            100,
            StrategyGroup(remarks = "Auto", strategy = StrategyGroupConstants.TYPE_LEAST_PING, proxyServerIds = listOf(10, 20)),
        )

        val plan = XrayOutboundPlanner.plan(
            input(group, listOf(group, a, b), listOf(RouteRule(outboundTag = "100")), defaultRouteOutboundTag = "100"),
        )

        assertEquals(listOf("proxy"), plan.balancers.map { it.tag })
        assertEquals(listOf("proxy-policy-10", "proxy-policy-20"), plan.proxyOutbounds.map { it.tag })
        assertEquals(listOf("proxy-policy-"), plan.observatorySelectors)
        assertEquals(plan.routeTargets.getValue("proxy"), plan.routeTargets.getValue("100"))
    }

    @Test
    fun aRuleNamingTheSelectedServerReusesItsOutbound() {
        val selected = node(1, "Selected", "selected.example")

        val plan = XrayOutboundPlanner.plan(
            input(selected, listOf(selected), listOf(RouteRule(outboundTag = "1"))),
        )

        assertEquals(listOf("proxy"), plan.proxyOutbounds.map { it.tag })
        assertEquals(plan.routeTargets.getValue("proxy"), plan.routeTargets.getValue("1"))
    }

    @Test
    fun twoGroupsThatWouldBuildTheSameBalancerShareIt() {
        val selected = node(1, "Selected", "selected.example")
        val a = node(10, "A", "a.example")
        val b = node(20, "B", "b.example")
        fun group(id: Int, interval: String) = record(
            id,
            StrategyGroup(
                remarks = "G$id",
                strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                proxyServerIds = listOf(10, 20),
                probeInterval = interval,
            ),
        )

        val plan = XrayOutboundPlanner.plan(
            input(
                selected,
                listOf(selected, group(100, "1m"), group(200, "10s"), a, b),
                listOf(RouteRule(outboundTag = "100"), RouteRule(outboundTag = "200")),
            ),
        )

        assertEquals(listOf("100"), plan.balancers.map { it.tag })
        assertEquals(plan.routeTargets.getValue("100"), plan.routeTargets.getValue("200"))
        // The shortest interval still wins, even from the group that shares the balancer.
        assertEquals("10s", plan.observatoryProbeInterval)
    }

    @Test
    fun aNaiveServerIsPlannedLikeAnyOutboundButNeverFragmented() {
        val naive = record(1, NaiveProxy(remarks = "Naive", server = "naive.example.com"))

        val plan = XrayOutboundPlanner.plan(input(naive, listOf(naive), enableFragment = true))

        assertEquals(listOf("proxy"), plan.proxyOutbounds.map { it.tag })
        assertEquals("naive", plan.proxyOutbounds.single().server?.toXrayOutbound("proxy")?.protocol)
        assertFalse(plan.proxyOutbounds.single().allowFragment)
        assertEquals(listOf("naive.example.com"), plan.dnsHostServers)
    }

    @Test
    fun aNaiveServerTakesPartInChains() {
        val hop1 = node(1, "Hop 1", "hop1.example")
        val naive = record(2, NaiveProxy(remarks = "Naive", server = "naive.example.com"))
        val chain = record(99, ChainProxy(remarks = "Chain", proxyServerIds = listOf(1, 2)))

        val plan = XrayOutboundPlanner.plan(input(chain, listOf(chain, hop1, naive), enableFragment = true))

        assertEquals(listOf("proxy", "proxy-chain-1"), plan.proxyOutbounds.map { it.tag })
        assertEquals("naive", plan.proxyOutbounds.first().server?.toXrayOutbound("x")?.protocol)
        assertEquals("proxy-chain-1", plan.proxyOutbounds.first().dialerProxyTag)
        assertTrue(plan.proxyOutbounds.all { !it.allowFragment })
        assertEquals(listOf("naive.example.com", "hop1.example"), plan.dnsHostServers)
    }

    @Test
    fun aNaiveServerIsAMemberOfAStrategyGroup() {
        val naive = record(1, NaiveProxy(remarks = "Naive", server = "naive.example.com"))
        val other = node(2, "Other", "other.example")
        val group = record(
            99,
            StrategyGroup(
                remarks = "Group",
                strategy = StrategyGroupConstants.TYPE_FALLBACK,
                proxyServerIds = listOf(1, 2),
            ),
        )

        val plan = XrayOutboundPlanner.plan(input(group, listOf(group, naive, other)))

        assertTrue(plan.proxyOutbounds.any { it.server is NaiveProxy })
        assertTrue("naive.example.com" in plan.dnsHostServers)
    }

    @Test
    fun aMemberThatCannotBecomeAnOutboundIsLeftOutInsteadOfBreakingTheBalancer() {
        val selected = node(1, "Selected", "selected.example")
        val good = node(10, "Good", "good.example")
        val broken = record(11, AmneziaWg(remarks = "No keys"))

        listOf(StrategyGroupConstants.TYPE_LEAST_PING, StrategyGroupConstants.TYPE_ROUND_ROBIN, StrategyGroupConstants.TYPE_FALLBACK)
            .forEach { strategy ->
                val group = record(100, StrategyGroup(remarks = "Auto", strategy = strategy, proxyServerIds = listOf(11, 10)))

                val plan = XrayOutboundPlanner.plan(
                    input(selected, listOf(selected, group, broken, good), listOf(RouteRule(outboundTag = "100"))),
                )

                assertEquals(listOf("100-policy-10"), plan.balancerMemberTags("100"), strategy)
                assertEquals("100-policy-10", plan.balancers.single().fallbackTag, strategy)
                assertEquals(setOf(11), plan.skippedMemberIds, strategy)
            }
    }

    @Test
    fun aMemberTheHostRefusesIsReplacedByTheNextOneInACappedBalancer() {
        val selected = node(1, "Selected", "selected.example")
        val members = (10..49).map { id -> node(id, "N$id", "n$id.example") }
        val group = record(
            100,
            StrategyGroup(remarks = "Auto", strategy = StrategyGroupConstants.TYPE_LEAST_PING, proxyServerIds = members.map { it.id }),
        )

        val plan = XrayOutboundPlanner.plan(
            input(selected, listOf(selected, group) + members, listOf(RouteRule(outboundTag = "100")))
                .copy(isUsableMember = { server -> (server as VLESS).server != "n12.example" }),
        )

        assertEquals((10..26).filter { it != 12 }.map { "100-policy-$it" }, plan.balancerMemberTags("100"))
        assertEquals(setOf(12), plan.skippedMemberIds)
    }

    @Test
    fun aBalancerKeepsOneAmneziaWgTunnelBecauseCoreRunsOnlyOne() {
        val selected = node(1, "Selected", "selected.example")
        val plain = node(10, "Plain", "plain.example")
        val first = record(11, awg("198.51.100.1"))
        val second = record(12, awg("198.51.100.2"))
        val sameAsFirst = record(13, awg("198.51.100.1"))
        fun planWith(selectedMemberId: Int?) = XrayOutboundPlanner.plan(
            input(
                selected,
                listOf(
                    selected,
                    record(
                        100,
                        StrategyGroup(
                            remarks = "Auto",
                            strategy = StrategyGroupConstants.TYPE_LEAST_PING,
                            proxyServerIds = listOf(10, 11, 12, 13),
                            selectedMemberId = selectedMemberId,
                        ),
                    ),
                    plain, first, second, sameAsFirst,
                ),
                listOf(RouteRule(outboundTag = "100")),
            ),
        )

        assertEquals(listOf("100-policy-10", "100-policy-11", "100-policy-13"), planWith(null).balancerMemberTags("100"))
        // The member in use decides which tunnel stays.
        assertEquals(setOf("100-policy-10", "100-policy-12"), planWith(12).balancerMemberTags("100").toSet())
    }

    @Test
    fun aBalancerGivesWayToTheAmneziaWgServerARuleNamesDirectly() {
        val group = record(
            100,
            StrategyGroup(remarks = "Auto", strategy = StrategyGroupConstants.TYPE_LEAST_PING, proxyServerIds = listOf(10, 11)),
        )
        val plain = node(10, "Plain", "plain.example")
        val member = record(11, awg("198.51.100.1"))
        val named = record(12, awg("198.51.100.2"))

        val plan = XrayOutboundPlanner.plan(
            input(group, listOf(group, plain, member, named), listOf(RouteRule(outboundTag = "12"))),
        )

        assertEquals(listOf("proxy-policy-10"), plan.balancerMemberTags("proxy"))
        assertEquals(1, plan.proxyOutbounds.count { it.tag == "12" })
    }

    @Test
    fun aBalancerWithNoUsableMemberNamesTheGroup() {
        val raw = record(11, Custom(remarks = "Direct only", configJson = """{"outbounds":[{"tag":"direct","protocol":"freedom"}]}"""))
        val group = record(
            100,
            StrategyGroup(remarks = "Auto", strategy = StrategyGroupConstants.TYPE_LEAST_PING, proxyServerIds = listOf(11)),
        )

        val error = assertFailsWith<IllegalStateException> { XrayOutboundPlanner.plan(input(group, listOf(group, raw))) }

        assertTrue("'Auto'" in error.message.orEmpty(), error.message)
    }

    private fun XrayOutboundPlan.balancerMemberTags(tag: String): List<String> =
        proxyOutbounds.map { it.tag }.filter { it.startsWith("$tag-policy-") }

    private fun awg(host: String) = AmneziaWg(
        remarks = "awg",
        server = host,
        secretKey = "aGVsbG8gd29ybGQgdGhpcyBpcyBhIHZhbGlkIGtleSE=",
        publicKey = "YW5vdGhlciB2YWxpZCBrZXkgZm9yIHRlc3Rpbmcgb2s=",
        s3 = "60",
        s4 = "80",
    )

    private fun input(
        selected: ProxyServerRow,
        servers: List<ProxyServerRow>,
        routeRules: List<RouteRule> = emptyList(),
        defaultRouteOutboundTag: String = "proxy",
        groups: List<ShadowrocketPolicyGroup> = emptyList(),
        trafficConfigContentById: Map<Int, String> = emptyMap(),
        enableLocalDns: Boolean = true,
        enableFragment: Boolean = false,
        subscriptionPingUrl: String = "https://subscription.example/check",
    ) = XrayOutboundPlanningInput(
        selectedServer = selected,
        servers = servers,
        routeRules = routeRules,
        defaultRouteOutboundTag = defaultRouteOutboundTag,
        shadowrocketPolicyGroups = groups,
        trafficConfigContentById = trafficConfigContentById,
        enableLocalDns = enableLocalDns,
        enableFragment = enableFragment,
        subscriptionPingUrl = subscriptionPingUrl,
        stripLeadingFlag = { value -> value },
    )

    private fun node(
        id: Int,
        remarks: String,
        host: String,
        latency: String = "",
    ) = ProxyServerRow(
        id = id,
        groupId = 1,
        server = VLESS(
            remarks = remarks,
            id = "00000000-0000-0000-0000-${id.toString().padStart(12, '0')}",
            server = host,
            port = "443",
        ),
        latency = latency,
    )

    private fun record(id: Int, server: ProxyServer<*>) = ProxyServerRow(
        id = id,
        groupId = 1,
        server = server,
    )

    @Test
    fun aLeastLoadGroupWithSettingsIsJudgedBySeveralChecksAndKeepsAllItsMembers() {
        val members = (1..20).map { id -> node(id, "S$id", "s$id.example") }
        val settings = LeastLoadSettings(expected = 2, sampling = 5)
        fun planOf(strategy: String, leastLoad: LeastLoadSettings?) = StrategyGroup(
            remarks = "LTE",
            strategy = strategy,
            proxyServerIds = members.map { it.id },
            leastLoad = leastLoad,
        ).let { group -> XrayOutboundPlanner.plan(input(selected = record(100, group), servers = listOf(record(100, group)) + members)) }

        val plan = planOf(StrategyGroupConstants.TYPE_LEAST_LOAD, settings)
        assertEquals(5, plan.burstSampling)
        assertEquals(settings, plan.balancers.single().leastLoad)
        assertEquals(20, plan.proxyOutbounds.size)

        // A group without settings, and settings left behind by another strategy, work as before.
        for (plain in listOf(
            planOf(StrategyGroupConstants.TYPE_LEAST_LOAD, null),
            planOf(StrategyGroupConstants.TYPE_LEAST_PING, settings),
        )) {
            assertNull(plain.burstSampling)
            assertNull(plain.balancers.single().leastLoad)
            assertEquals(BalancerProbeMemberLimit, plain.proxyOutbounds.size)
        }
    }
}

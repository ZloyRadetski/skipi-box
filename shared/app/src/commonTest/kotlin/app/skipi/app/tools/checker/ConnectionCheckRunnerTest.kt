// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import features.tools.reachability.CheckAddress
import features.tools.reachability.CheckerCountry
import features.tools.reachability.CheckerService
import features.tools.reachability.CheckerSettings
import features.tools.reachability.ControlGroup
import features.tools.reachability.CountryList
import features.tools.reachability.GroupScore
import features.tools.reachability.NetworkVerdict
import features.tools.reachability.ProbeResult
import features.tools.reachability.ProbeStage
import features.tools.reachability.ServiceList
import features.tools.reachability.ServiceStatus
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConnectionCheckRunnerTest {
    private val russia = CountryList(
        version = 1,
        country = CheckerCountry.Russia,
        local = listOf("ya.ru", "vk.com"),
        foreign = listOf("example.com", "github.com"),
        blocked = listOf("instagram.com", "x.com"),
    )
    private val services = ServiceList(
        version = 1,
        services = listOf(
            CheckerService("chatgpt", "ChatGPT", "https://chatgpt.com/", listOf("unsupported_country")),
            CheckerService("youtube", "YouTube", "https://www.youtube.com/"),
        ),
    )

    private val ok = ProbeResult.Answered(200, "", 50)
    private val dropped = ProbeResult.Failed(ProbeStage.Timeout)

    /** A whitelisted network: only Russian sites open directly; everything opens through the tunnel. */
    private val whitelistedProbe = object : ReachabilityProbe {
        val calls = mutableListOf<Pair<String, ProbePath>>()
        override suspend fun probe(address: CheckAddress, path: ProbePath): ProbeResult {
            calls += address.host to path
            return when {
                path == ProbePath.Tunnel -> ok
                address.host.endsWith(".ru") || address.host == "vk.com" -> ok
                else -> dropped
            }
        }
    }

    @Test
    fun theDirectPathGivesTheVerdictAndTheTunnelGivesTheServices() = runTest {
        val plan = ConnectionCheckPlan.of(russia, services, CheckerSettings(), tunnel = true)
        val report = ConnectionCheckRunner(whitelistedProbe).run(plan) { _, _ -> }

        assertEquals(NetworkVerdict.Whitelist, report.verdict)
        assertEquals(GroupScore(2, 2), report.scores.getValue(ControlGroup.Local))
        assertEquals(GroupScore(0, 2), report.scores.getValue(ControlGroup.Foreign))
        assertEquals(listOf(ServiceStatus.Available, ServiceStatus.Available), report.services.map { it.status })
        // Services are only asked about through the tunnel; sites both ways.
        assertTrue(whitelistedProbe.calls.none { it.first == "chatgpt.com" && it.second == ProbePath.Direct })
        val github = report.sites.single { it.address == "github.com" }
        assertEquals(dropped, github.direct)
        assertEquals(ok, github.tunnel)
        assertEquals(ControlGroup.Foreign, github.group)
    }

    @Test
    fun withoutATunnelServicesAreCheckedDirectlyAndSitesOnlyOnce() = runTest {
        val plan = ConnectionCheckPlan.of(russia, services, CheckerSettings(), tunnel = false)
        val report = ConnectionCheckRunner(whitelistedProbe).run(plan) { _, _ -> }

        assertEquals(listOf(ServiceStatus.Unreachable, ServiceStatus.Unreachable), report.services.map { it.status })
        assertTrue(report.sites.all { it.tunnel == null })
        assertTrue(whitelistedProbe.calls.none { it.second == ProbePath.Tunnel })
    }

    @Test
    fun switchedOffEntriesAreSkippedAndOwnAddressesAreAdded() = runTest {
        val settings = CheckerSettings(disabled = setOf("youtube", "x.com"), custom = listOf("https://my.example.org/", "1.2.3.4:443"))
        val plan = ConnectionCheckPlan.of(russia, services, settings, tunnel = true)
        val report = ConnectionCheckRunner(whitelistedProbe).run(plan) { _, _ -> }

        assertEquals(listOf("chatgpt"), report.services.map { it.service.id })
        assertNull(report.sites.firstOrNull { it.address == "x.com" })
        val own = report.sites.filter { it.group == null }.map { it.address }
        assertEquals(listOf("https://my.example.org/", "1.2.3.4:443"), own)
    }

    @Test
    fun progressCountsEveryProbe() = runTest {
        val plan = ConnectionCheckPlan.of(russia, services, CheckerSettings(), tunnel = true)
        val seen = mutableListOf<Pair<Int, Int>>()
        ConnectionCheckRunner(whitelistedProbe).run(plan) { done, total -> seen += done to total }

        // Six sites both ways and two services through the tunnel.
        assertEquals(14, plan.probeCount)
        assertEquals(14 to 14, seen.last())
        assertEquals(14, seen.size)
    }

    @Test
    fun aServiceLockedForTheRegionSaysSo() = runTest {
        val probe = object : ReachabilityProbe {
            override suspend fun probe(address: CheckAddress, path: ProbePath): ProbeResult =
                if (address.host == "chatgpt.com") ProbeResult.Answered(403, "unsupported_country", 80) else ok
        }
        val plan = ConnectionCheckPlan.of(russia, services, CheckerSettings(), tunnel = true)
        val report = ConnectionCheckRunner(probe).run(plan) { _, _ -> }
        assertEquals(ServiceStatus.RegionLocked, report.services.first().status)
        assertEquals(NetworkVerdict.Open, report.verdict)
    }
}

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
        val report = ConnectionCheckRunner(whitelistedProbe).run(plan, onProgress = { _, _ -> })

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
        val report = ConnectionCheckRunner(whitelistedProbe).run(plan, onProgress = { _, _ -> })

        assertEquals(listOf(ServiceStatus.Unreachable, ServiceStatus.Unreachable), report.services.map { it.status })
        assertTrue(report.sites.all { it.tunnel == null })
        assertTrue(whitelistedProbe.calls.none { it.second == ProbePath.Tunnel })
    }

    @Test
    fun switchedOffEntriesAreSkippedAndOwnAddressesAreAdded() = runTest {
        val settings = CheckerSettings(disabled = setOf("youtube", "x.com"), custom = listOf("https://my.example.org/", "1.2.3.4:443"))
        val plan = ConnectionCheckPlan.of(russia, services, settings, tunnel = true)
        val report = ConnectionCheckRunner(whitelistedProbe).run(plan, onProgress = { _, _ -> })

        assertEquals(listOf("chatgpt"), report.services.map { it.service.id })
        assertNull(report.sites.firstOrNull { it.address == "x.com" })
        val own = report.sites.filter { it.group == null }.map { it.address }
        assertEquals(listOf("https://my.example.org/", "1.2.3.4:443"), own)
    }

    @Test
    fun progressCountsEveryProbe() = runTest {
        val plan = ConnectionCheckPlan.of(russia, services, CheckerSettings(), tunnel = true)
        val seen = mutableListOf<Pair<Int, Int>>()
        ConnectionCheckRunner(whitelistedProbe).run(plan, onProgress = { done, total -> seen += done to total })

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
        val report = ConnectionCheckRunner(probe).run(plan, onProgress = { _, _ -> })
        assertEquals(ServiceStatus.RegionLocked, report.services.first().status)
        assertEquals(NetworkVerdict.Open, report.verdict)
    }

    @Test
    fun everyProbeAskedReportsHowLongItTookOnItsPath() = runTest {
        val probe = ReachabilityProbe { address, path ->
            kotlinx.coroutines.delay(if (address.host == "instagram.com" && path == ProbePath.Direct) 5_000 else 100)
            if (address.host == "instagram.com" && path == ProbePath.Direct) dropped else ok
        }
        val plan = ConnectionCheckPlan.of(russia, services, CheckerSettings(), tunnel = true)
        val timings = mutableListOf<ProbeTiming>()

        ConnectionCheckRunner(probe, clock = { testScheduler.currentTime }).run(plan, { _, _ -> }, timings::add)

        assertEquals(plan.probeCount, timings.size)
        val slowest = timings.maxBy { it.millis }
        assertEquals(ProbeTiming("instagram.com", ProbePath.Direct, dropped, 5_000), slowest)
        assertEquals(ProbeTiming("YouTube", ProbePath.Tunnel, ok, 100), timings.single { it.name == "YouTube" })
    }
}

class ConnectionCheckRetryTest {
    private val youtube = CheckerService("youtube", "YouTube", "https://www.youtube.com/")
    private val plan = ConnectionCheckPlan(CheckerCountry.Russia, sites = emptyList(), services = listOf(youtube), tunnel = true)

    private class Scripted(vararg answers: ProbeResult) : ReachabilityProbe {
        private val queue = ArrayDeque(answers.toList())
        var asked = 0
        override suspend fun probe(address: CheckAddress, path: ProbePath): ProbeResult {
            asked++
            return queue.removeFirstOrNull() ?: queue.lastOrNull() ?: ProbeResult.Failed(ProbeStage.Timeout)
        }
    }

    @Test
    fun aConnectionThatHangsIsTriedAgain() = runTest {
        // Through a tunnel some connections hang at random; a browser tries again, and so does the check.
        val probe = Scripted(ProbeResult.Failed(ProbeStage.Timeout), ProbeResult.Failed(ProbeStage.Timeout), ProbeResult.Answered(200, "", 40))
        val report = ConnectionCheckRunner(probe).run(plan, onProgress = { _, _ -> })
        assertEquals(ServiceStatus.Available, report.services.single().status)
        assertEquals(3, probe.asked)
    }

    @Test
    fun aConnectionThatAlwaysHangsGivesUpAfterThreeTries() = runTest {
        val probe = Scripted()
        val report = ConnectionCheckRunner(probe).run(plan, onProgress = { _, _ -> })
        assertEquals(ServiceStatus.Unreachable, report.services.single().status)
        assertEquals(3, probe.asked)
    }

    @Test
    fun aClearRefusalIsNotTriedAgain() = runTest {
        val probe = Scripted(ProbeResult.Failed(ProbeStage.Dns))
        ConnectionCheckRunner(probe).run(plan, onProgress = { _, _ -> })
        assertEquals(1, probe.asked)
    }

    @Test
    fun progressCountsAnAddressOnceHoweverOftenItIsTried() = runTest {
        val probe = Scripted(ProbeResult.Failed(ProbeStage.Timeout), ProbeResult.Answered(200, "", 40))
        val progress = mutableListOf<Pair<Int, Int>>()
        ConnectionCheckRunner(probe).run(plan, onProgress = { done, total -> progress += done to total })
        assertEquals(listOf(1 to 1), progress)
    }
}

class ConnectionCheckPlanEditsTest {
    @Test
    fun theCheckUsesTheSitesAsTheUserEditedThem() {
        val russia = CountryList(1, CheckerCountry.Russia, local = listOf("ya.ru", "sberbank.ru"), foreign = listOf("example.com"), blocked = listOf("x.com"))
        val settings = CheckerSettings()
            .withoutSite(CheckerCountry.Russia, "sberbank.ru")
            .withSite(CheckerCountry.Russia, ControlGroup.Local, "rbc.ru")!!
        val plan = ConnectionCheckPlan.of(russia, ServiceList(1, emptyList()), settings, tunnel = false)
        assertEquals(
            listOf("ya.ru" to ControlGroup.Local, "https://rbc.ru/" to ControlGroup.Local, "example.com" to ControlGroup.Foreign, "x.com" to ControlGroup.Blocked),
            plan.sites.map { it.address to it.group },
        )
    }
}

class ConnectionCheckSpeedTest {
    private val youtube = CheckerService("youtube", "YouTube", "https://www.youtube.com/")

    @Test
    fun theDirectPathIsNotTriedAgain() = runTest {
        // A site blocked on the line hangs every time: trying again only makes the check slower.
        var asked = 0
        val probe = ReachabilityProbe { _, _ -> asked++; ProbeResult.Failed(ProbeStage.Timeout) }
        val plan = ConnectionCheckPlan(CheckerCountry.Russia, sites = emptyList(), services = listOf(youtube), tunnel = false)
        ConnectionCheckRunner(probe).run(plan, onProgress = { _, _ -> })
        assertEquals(1, asked)
    }

    @Test
    fun aTunnelAnswerThatIsSlowToComeIsRacedByAnotherTry() = runTest {
        // The first try hangs until its timeout; a second one starts meanwhile and answers at once.
        var asked = 0
        val probe = ReachabilityProbe { _, _ ->
            asked++
            if (asked == 1) {
                kotlinx.coroutines.delay(5_000)
                ProbeResult.Failed(ProbeStage.Timeout)
            } else {
                ProbeResult.Answered(200, "", 40)
            }
        }
        val plan = ConnectionCheckPlan(CheckerCountry.Russia, sites = emptyList(), services = listOf(youtube), tunnel = true)
        val report = ConnectionCheckRunner(probe).run(plan, onProgress = { _, _ -> })
        assertEquals(ServiceStatus.Available, report.services.single().status)
        assertTrue(testScheduler.currentTime < 5_000, "took ${testScheduler.currentTime} ms")
    }
}

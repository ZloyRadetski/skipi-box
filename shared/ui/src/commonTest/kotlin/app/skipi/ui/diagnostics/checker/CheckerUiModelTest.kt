// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.diagnostics.checker

import app.skipi.app.home.ProxyGroupSummary
import app.skipi.app.home.ProxyServerSummary
import app.skipi.app.tools.checker.ConnectionReport
import app.skipi.app.tools.checker.SearchOutcome
import app.skipi.app.tools.checker.ServerSearchResult
import app.skipi.app.tools.checker.ServiceCheck
import app.skipi.app.tools.checker.SiteCheck
import features.tools.reachability.CheckerCountry
import features.tools.reachability.CheckerService
import features.tools.reachability.ControlGroup
import features.tools.reachability.NetworkVerdict
import features.tools.reachability.ProbeResult
import features.tools.reachability.ProbeStage
import features.tools.reachability.ServiceStatus
import kotlin.test.Test
import kotlin.test.assertEquals

class CheckerUiModelTest {
    private fun server(id: Int, title: String = "S$id", group: String? = null, balancer: Boolean = false) =
        ProxyServerSummary(id = id.toString(), title = title, address = "", protocol = "vless", groupId = group, isStrategyGroup = balancer)

    private val servers = listOf(
        server(1, group = "sub"),
        server(2, group = "sub"),
        server(3, balancer = true),
        server(4),
    )
    private val groups = listOf(
        ProxyGroupSummary(id = "sub", title = "Основная", serverCount = 2, enabled = true, serverIds = setOf("1", "2", "3")),
        ProxyGroupSummary(id = "empty", title = "Пустая", serverCount = 0, enabled = true, serverIds = emptySet()),
    )

    @Test
    fun scopesAreTheMarkedServersEachGroupAndEverything() {
        val scopes = checkerServerScopes(groups, servers, marked = setOf("2", "4"))
        assertEquals(
            listOf(
                CheckerServerScope(CheckerServerScope.MarkedId, null, listOf(2, 4)),
                CheckerServerScope("sub", "Основная", listOf(1, 2)),
                CheckerServerScope(CheckerServerScope.AllId, null, listOf(1, 2, 4)),
            ),
            scopes,
        )
    }

    @Test
    fun withoutMarkedServersThereIsNoSuchScope() {
        assertEquals(listOf("sub", CheckerServerScope.AllId), checkerServerScopes(groups, servers, marked = emptySet()).map { it.id })
    }

    @Test
    fun aBalancerIsNeverSearched() {
        assertEquals(emptyList(), checkerServerScopes(emptyList(), listOf(server(3, balancer = true)), setOf("3")).flatMap { it.serverIds })
    }

    @Test
    fun servicesThatFailComeFirst() {
        fun check(id: String, status: ServiceStatus) = ServiceCheck(CheckerService(id, id, "https://$id.com/"), status, ProbeResult.Connected(1))
        val report = ConnectionReport(
            country = CheckerCountry.Russia,
            verdict = NetworkVerdict.Open,
            scores = emptyMap(),
            services = listOf(
                check("a", ServiceStatus.Available),
                check("b", ServiceStatus.Unreachable),
                check("c", ServiceStatus.RegionLocked),
            ),
            sites = emptyList(),
            tunnel = true,
        )
        assertEquals(listOf("b", "c", "a"), checkerTiles(report, pinned = emptyList()).map { it.id })
    }

    @Test
    fun pinnedSitesBecomeTilesBesideTheServices() {
        val report = ConnectionReport(
            country = CheckerCountry.Russia,
            verdict = NetworkVerdict.Open,
            scores = emptyMap(),
            services = listOf(ServiceCheck(CheckerService("gemini", "Gemini", "https://gemini.google.com/"), ServiceStatus.Available, ProbeResult.Connected(1))),
            sites = listOf(
                SiteCheck("ya.ru", ControlGroup.Local, direct = ProbeResult.Connected(5), tunnel = ProbeResult.Failed(ProbeStage.Timeout)),
                SiteCheck("https://my.example.org/", null, direct = ProbeResult.Failed(ProbeStage.Dns), tunnel = ProbeResult.Connected(9)),
                SiteCheck("x.com", ControlGroup.Blocked, direct = ProbeResult.Failed(ProbeStage.Cutoff), tunnel = ProbeResult.Connected(9)),
            ),
            tunnel = true,
        )
        val tiles = checkerTiles(report, pinned = listOf("https://my.example.org/", "ya.ru", "gone.example"))

        // A site is judged by the path apps take: through the tunnel when there is one.
        assertEquals(listOf("ya.ru", "gemini", "https://my.example.org/"), tiles.map { it.id })
        assertEquals(listOf("ya.ru", "Gemini", "my.example.org"), tiles.map { it.title })
        assertEquals(ServiceStatus.Unreachable, tiles.first().status)
        assertEquals("ya.ru", tiles.first().site?.address)
    }

    @Test
    fun onlyPinnedSitesCanBeUnpinnedFromTheirTile() {
        val report = ConnectionReport(
            country = CheckerCountry.Russia,
            verdict = NetworkVerdict.Open,
            scores = emptyMap(),
            services = listOf(ServiceCheck(CheckerService("gemini", "Gemini", "https://gemini.google.com/"), ServiceStatus.Available, ProbeResult.Connected(1))),
            sites = listOf(SiteCheck("ya.ru", ControlGroup.Local, direct = ProbeResult.Connected(5), tunnel = null)),
            tunnel = false,
        )

        val tiles = checkerTiles(report, pinned = listOf("ya.ru")).associateBy { it.id }

        assertEquals(true, tiles.getValue("ya.ru").unpinnable)
        assertEquals(false, tiles.getValue("gemini").unpinnable)
    }

    @Test
    fun pinnedWebSitesCanBeSearchedFor() {
        val choices = searchChoices(
            services = listOf(CheckerService("gemini", "Gemini", "https://gemini.google.com/")),
            custom = listOf("https://my.example.org/"),
            isEnabled = { true },
            pinned = listOf("https://my.example.org/", "ya.ru", "1.2.3.4:443"),
        )
        assertEquals(listOf("gemini", "https://my.example.org/", "ya.ru"), choices.map { it.id })
        assertEquals("ya.ru", choices.last().title)
    }

    @Test
    fun searchResultsNameTheirServers() {
        val rows = searchRows(
            listOf(ServerSearchResult(4, SearchOutcome.Fits(40)), ServerSearchResult(9, SearchOutcome.NoAnswer)),
            servers,
        )
        assertEquals(listOf("S4", "#9"), rows.map { it.title })
    }
}

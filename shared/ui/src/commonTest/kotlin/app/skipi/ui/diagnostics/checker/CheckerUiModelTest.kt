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
import features.tools.reachability.CountryList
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
    fun scopesAreTheMarkedServersEachGroupEverythingAndThePickedOnes() {
        val scopes = checkerServerScopes(groups, servers, marked = setOf("2", "4"), picked = setOf(1))
        assertEquals(
            listOf(
                CheckerServerScope(CheckerServerScope.MarkedId, null, listOf(2, 4)),
                CheckerServerScope("sub", "Основная", listOf(1, 2)),
                CheckerServerScope(CheckerServerScope.AllId, null, listOf(1, 2, 4)),
                CheckerServerScope(CheckerServerScope.PickedId, null, listOf(1)),
            ),
            scopes,
        )
    }

    @Test
    fun withoutMarkedServersThereIsNoSuchScope() {
        assertEquals(listOf("sub", CheckerServerScope.AllId, CheckerServerScope.PickedId), checkerServerScopes(groups, servers, marked = emptySet()).map { it.id })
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
    fun everyTileCanBeUnpinnedAndAnUnpinnedServiceHasNone() {
        val report = ConnectionReport(
            country = CheckerCountry.Russia,
            verdict = NetworkVerdict.Open,
            scores = emptyMap(),
            services = listOf(
                ServiceCheck(CheckerService("gemini", "Gemini", "https://gemini.google.com/"), ServiceStatus.Available, ProbeResult.Connected(1)),
                ServiceCheck(CheckerService("claude", "Claude", "https://claude.ai/"), ServiceStatus.Available, ProbeResult.Connected(1)),
            ),
            sites = listOf(SiteCheck("ya.ru", ControlGroup.Local, direct = ProbeResult.Connected(5), tunnel = null)),
            tunnel = false,
        )

        val tiles = checkerTiles(report, pinned = listOf("ya.ru"), unpinnedServices = setOf("claude")).associateBy { it.id }

        assertEquals(setOf("gemini", "ya.ru"), tiles.keys)
        assertEquals(CheckerTileKind.Service, tiles.getValue("gemini").kind)
        assertEquals(CheckerTileKind.Site, tiles.getValue("ya.ru").kind)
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
        // Only the user's own addresses can be taken away from the search; a pinned list site cannot.
        assertEquals(listOf(false, true, false), choices.map { it.removable })
    }

    // Every web address the checker knows can be searched for: the services, the user's own and pinned ones, and
    // the country's list sites, each once, in that order of groups.
    @Test
    fun everySiteOfTheCountrysListCanBeSearchedForInItsGroup() {
        val choices = searchChoices(
            services = listOf(
                CheckerService("gemini", "Gemini", "https://gemini.google.com/"),
                CheckerService("off", "Off", "https://off.example/"),
            ),
            custom = emptyList(),
            isEnabled = { it != "off" },
            pinned = listOf("x.com"),
            country = CountryList(
                version = 1,
                country = CheckerCountry.Russia,
                local = listOf("ya.ru", "1.2.3.4:443"),
                foreign = listOf("github.com"),
                blocked = listOf("https://x.com/", "discord.com"),
            ),
        )
        assertEquals(listOf("gemini", "x.com", "discord.com", "github.com", "ya.ru"), choices.map { it.id })
        assertEquals(
            listOf(SearchChoiceGroup.Services, SearchChoiceGroup.Own, SearchChoiceGroup.Blocked, SearchChoiceGroup.Foreign, SearchChoiceGroup.Local),
            choices.map { it.group },
        )
    }

    // Servers are picked in the balancer's server picker: a section per group, then the servers in no group;
    // balancers are left out, and the sections are plain ones, so a header picks the servers it shows.
    @Test
    fun serversArePickedInTheBalancersPickerAGroupASection() {
        val scopes = checkerServerScopes(groups, servers, marked = emptySet())
        val sections = checkerPickerGroups(servers, scopes, ungroupedTitle = "Без группы")
        assertEquals(listOf("Основная", "Без группы"), sections.map { it.title })
        assertEquals(listOf(listOf(1, 2), listOf(4)), sections.map { section -> section.items.map { it.id } })
        assertEquals(listOf(null, null), sections.map { it.subscriptionGroupId })
        assertEquals("vless", sections.first().items.first().subtitle)
    }

    @Test
    fun thePickedScopeHoldsOnlyServersThatStillExist() {
        val scopes = checkerServerScopes(groups, servers, marked = emptySet(), picked = setOf(4, 3, 99))
        val picked = scopes.single { it.id == CheckerServerScope.PickedId }
        assertEquals(listOf(4), picked.serverIds)
        assertEquals(CheckerServerScope.AllId, scopes[scopes.size - 2].id)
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

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.diagnostics.checker

import app.skipi.app.home.ProxyGroupSummary
import app.skipi.app.home.ProxyServerSummary
import app.skipi.app.tools.checker.ConnectionReport
import app.skipi.app.tools.checker.SearchOutcome
import app.skipi.app.tools.checker.ServerSearchResult
import app.skipi.app.tools.checker.ServiceCheck
import features.tools.reachability.CheckerCountry
import features.tools.reachability.CheckerService
import features.tools.reachability.NetworkVerdict
import features.tools.reachability.ProbeResult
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
        assertEquals(listOf("b", "c", "a"), serviceTiles(report).map { it.service.id })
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

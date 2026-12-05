// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.diagnostics.checker

import app.skipi.app.home.ProxyGroupSummary
import app.skipi.app.home.ProxyHomeGroupKind
import app.skipi.app.home.ProxyServerSummary
import app.skipi.app.tools.checker.ConnectionReport
import app.skipi.app.tools.checker.SearchOutcome
import app.skipi.app.tools.checker.ServerSearchResult
import app.skipi.app.tools.checker.ServiceCheck
import features.tools.reachability.ServiceStatus

/**
 * Where a server search looks: the servers marked in the list ([MarkedId]), one group of servers, or all of them
 * ([AllId]). [title] is null for the two built-in scopes, which the screen names itself.
 */
data class CheckerServerScope(val id: String, val title: String?, val serverIds: List<Int>) {
    companion object {
        const val MarkedId = "marked"
        const val AllId = "all"
    }
}

/** The scopes a search can take, from the server list the home screen shows. Balancers are left out: each one is many servers. */
fun checkerServerScopes(
    groups: List<ProxyGroupSummary>,
    servers: List<ProxyServerSummary>,
    marked: Set<String>,
): List<CheckerServerScope> {
    val searchable = servers.filter { !it.isStrategyGroup && it.canTest }
    fun ids(filter: (ProxyServerSummary) -> Boolean) = searchable.filter(filter).mapNotNull { it.id.toIntOrNull() }
    return buildList {
        ids { it.id in marked }.takeIf { it.isNotEmpty() }?.let { add(CheckerServerScope(CheckerServerScope.MarkedId, null, it)) }
        for (group in groups) {
            if (group.kind == ProxyHomeGroupKind.All || group.kind == ProxyHomeGroupKind.AutoBalancer) continue
            val members = group.serverIds
            val inGroup = ids { server -> if (members != null) server.id in members else server.groupId == group.id }
            if (inGroup.isNotEmpty()) add(CheckerServerScope(group.id, group.title, inGroup))
        }
        ids { true }.takeIf { it.isNotEmpty() }?.let { add(CheckerServerScope(CheckerServerScope.AllId, null, it)) }
    }
}

/** Service tiles: the ones that do not work first, so a problem is seen without scrolling. */
fun serviceTiles(report: ConnectionReport): List<ServiceCheck> =
    report.services.sortedBy { check ->
        when (check.status) {
            ServiceStatus.Unreachable -> 0
            ServiceStatus.RegionLocked -> 1
            ServiceStatus.Available -> 2
        }
    }

/** One row of the search results. */
data class SearchRow(val serverId: Int, val title: String, val flag: String?, val outcome: SearchOutcome)

/** Names the servers of [results]; a server deleted meanwhile keeps its number. */
fun searchRows(results: List<ServerSearchResult>, servers: List<ProxyServerSummary>): List<SearchRow> {
    val byId = servers.associateBy { it.id }
    return results.map { result ->
        val server = byId[result.serverId.toString()]
        SearchRow(result.serverId, server?.title ?: "#${result.serverId}", server?.flag, result.outcome)
    }
}

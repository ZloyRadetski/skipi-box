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
import app.skipi.app.tools.checker.SiteCheck
import features.tools.reachability.CheckAddress
import features.tools.reachability.ReachabilityPolicy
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

/** A tile of the checker screen: a service of the list ([service]), or a site the user pinned ([site]). */
data class CheckerTile(
    val id: String,
    val title: String,
    val status: ServiceStatus,
    val service: ServiceCheck? = null,
    val site: SiteCheck? = null,
) {
    /** A site's tile is there because it was pinned; the services of the list always are. */
    val unpinnable: Boolean get() = site != null
}

/**
 * The tiles: services, and the [pinned] sites the report has. A site is judged by the path apps take, through the
 * tunnel when there is one. The ones that do not work come first.
 */
fun checkerTiles(report: ConnectionReport, pinned: List<String>): List<CheckerTile> {
    val services = report.services.map { CheckerTile(it.service.id, it.service.name, it.status, service = it) }
    val sites = pinned.mapNotNull { key -> report.sites.firstOrNull { it.address == key } }.map { site ->
        val reached = ReachabilityPolicy.reached(site.tunnel ?: site.direct)
        CheckerTile(
            id = site.address,
            title = CheckAddress.parse(site.address)?.host ?: site.address,
            status = if (reached) ServiceStatus.Available else ServiceStatus.Unreachable,
            site = site,
        )
    }
    return (services + sites).sortedBy { it.status.rank() }
}

private fun ServiceStatus.rank() = when (this) {
    ServiceStatus.Unreachable -> 0
    ServiceStatus.RegionLocked -> 1
    ServiceStatus.Available -> 2
}

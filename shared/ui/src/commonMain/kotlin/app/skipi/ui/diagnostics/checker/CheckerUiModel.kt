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
import app.skipi.ui.server.editor.StrategyMemberSelectorGroup
import app.skipi.ui.server.editor.StrategyMemberSelectorItem
import features.tools.reachability.CheckAddress
import features.tools.reachability.ReachabilityPolicy
import features.tools.reachability.ServiceStatus

/**
 * Where a server search looks: the servers marked in the list ([MarkedId]), one group of servers, all of them
 * ([AllId]), or the ones the user picked one by one ([PickedId]). [title] is null for the built-in scopes, which the
 * screen names itself.
 */
data class CheckerServerScope(val id: String, val title: String?, val serverIds: List<Int>) {
    companion object {
        const val MarkedId = "marked"
        const val AllId = "all"
        const val PickedId = "picked"
    }
}

/** The servers a search can ask: balancers are left out, each one is many servers. */
private fun List<ProxyServerSummary>.searchable() = filter { !it.isStrategyGroup && it.canTest && it.id.toIntOrNull() != null }

/**
 * The scopes a search can take, from the server list the home screen shows: the [marked] servers, each group,
 * everything, and the [picked] servers that still exist (the last one is always there, empty or not).
 */
fun checkerServerScopes(
    groups: List<ProxyGroupSummary>,
    servers: List<ProxyServerSummary>,
    marked: Set<String>,
    picked: Set<Int> = emptySet(),
): List<CheckerServerScope> {
    val searchable = servers.searchable()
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
        add(CheckerServerScope(CheckerServerScope.PickedId, null, ids { it.id.toInt() in picked }))
    }
}

/**
 * The servers to pick for the search, as the balancer's server picker shows them: a section per group of [scopes]
 * (a server can be in more than one), then the ones in no group under [ungroupedTitle]. Balancers are left out. The
 * sections are plain ones (no subscription id): ticking a header picks the servers it shows now.
 */
fun checkerPickerGroups(
    servers: List<ProxyServerSummary>,
    scopes: List<CheckerServerScope>,
    ungroupedTitle: String,
): List<StrategyMemberSelectorGroup> {
    val byId = servers.searchable().associateBy { it.id.toInt() }
    fun item(id: Int): StrategyMemberSelectorItem? = byId[id]?.let { server ->
        StrategyMemberSelectorItem(
            id = id,
            displayTitle = server.title,
            flag = server.flag,
            subtitle = listOfNotNull(server.protocol.takeIf(String::isNotBlank), server.transport?.takeIf(String::isNotBlank))
                .joinToString(" • ").ifEmpty { null },
        )
    }
    val builtIn = setOf(CheckerServerScope.MarkedId, CheckerServerScope.AllId, CheckerServerScope.PickedId)
    val groups = scopes.filter { it.id !in builtIn }
    val grouped = groups.flatMapTo(HashSet()) { it.serverIds }
    val ungrouped = byId.keys.filterNot(grouped::contains)
    return groups.map { scope -> StrategyMemberSelectorGroup(scope.id, scope.title.orEmpty(), scope.serverIds.mapNotNull(::item)) } +
        listOfNotNull(
            ungrouped.takeIf { it.isNotEmpty() }?.let { ids -> StrategyMemberSelectorGroup("ungrouped", ungroupedTitle, ids.mapNotNull(::item)) },
        )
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

/** What a tile stands for: a service of the list, or a site the user pinned. */
enum class CheckerTileKind { Service, Site }

/** A tile of the checker screen: a service of the list ([service]), or a site the user pinned ([site]). Each can be unpinned. */
data class CheckerTile(
    val id: String,
    val title: String,
    val status: ServiceStatus,
    val service: ServiceCheck? = null,
    val site: SiteCheck? = null,
) {
    val kind: CheckerTileKind get() = if (site != null) CheckerTileKind.Site else CheckerTileKind.Service
}

/**
 * The tiles: the services the user has not unpinned ([unpinnedServices]), and the [pinned] sites the report has. A
 * site is judged by the path apps take, through the tunnel when there is one. The ones that do not work come first.
 */
fun checkerTiles(report: ConnectionReport, pinned: List<String>, unpinnedServices: Set<String> = emptySet()): List<CheckerTile> {
    val services = report.services
        .filter { it.service.id !in unpinnedServices }
        .map { CheckerTile(it.service.id, it.service.name, it.status, service = it) }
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

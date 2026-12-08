// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import features.subscription.shown
import features.proxy.server.list.isLatencyFailureText
import kotlinx.coroutines.flow.MutableStateFlow

/** Builds the catalog-dependent part of Home and keeps the last result. */
internal class ProxyHomeCatalogProjector {
    /** Last catalog projection; runtime-only updates (connect, status, IP) reuse it as is. */
    private val catalogCache = MutableStateFlow<ProxyHomeCatalogProjection?>(null)

    /**
     * Search, sort, selection marking and bucketing depend only on the catalog and the local
     * presentation, never on tunnel state, so a connect/disconnect keeps the previous result.
     */
    fun catalogProjection(
        source: ProxyHomeInput,
        query: String,
        selectedServerId: String?,
        collapsedGroupIds: Set<String>,
        expandedSectionIds: Map<String, Map<String, Boolean>> = emptyMap(),
    ): ProxyHomeCatalogProjection {
        catalogCache.value?.let { cached ->
            if (cached.matches(source, query, selectedServerId, collapsedGroupIds, expandedSectionIds)) return cached
        }

        val filteredServers = if (query.isNotEmpty()) {
            source.servers.filter { server ->
                (server.searchText ?: server.sortKey ?: server.title)
                    .contains(query, ignoreCase = true)
            }
        } else {
            source.servers
        }

        // A stable second sort: pinned servers lead and both parts keep the order of the chosen sort.
        val sortedServers = sortServers(filteredServers, source.sortMode).let { sorted ->
            if (sorted.none { it.pinned }) sorted else sorted.sortedBy { !it.pinned }
        }
        val processedServers = sortedServers.map { server ->
            val selected = server.id == selectedServerId
            // The host already marks the selection, so most rows keep their instance instead of being copied.
            if (server.selected == selected) server else server.copy(selected = selected)
        }

        val groupBuckets = HashMap<String, ArrayList<ProxyServerSummary>>(source.groups.size)
        val serverIdToExplicitGroupIds = HashMap<String, MutableList<String>>()
        val legacyGroupIdToGroupIds = HashMap<String, MutableList<String>>()

        for (group in source.groups) {
            groupBuckets[group.id] = ArrayList()
            val serverIds = group.serverIds
            if (serverIds != null) {
                for (serverId in serverIds) {
                    serverIdToExplicitGroupIds.getOrPut(serverId) { ArrayList() }.add(group.id)
                }
            } else {
                legacyGroupIdToGroupIds.getOrPut(group.id) { ArrayList() }.add(group.id)
            }
        }

        for (server in processedServers) {
            val explicitGroups = serverIdToExplicitGroupIds[server.id]
            if (explicitGroups != null) {
                for (groupId in explicitGroups) {
                    groupBuckets[groupId]?.add(server)
                }
            }
            val legacyGroups = server.groupId?.let { legacyGroupIdToGroupIds[it] }
            if (legacyGroups != null) {
                for (groupId in legacyGroups) {
                    groupBuckets[groupId]?.add(server)
                }
            }
        }

        val pages = source.groups.map { group ->
            val pageServers = groupBuckets[group.id] ?: emptyList()
            ProxyHomePageUiState(
                group = group,
                servers = pageServers,
                subscription = group.subscription,
                subscriptionExpanded = group.id !in collapsedGroupIds,
                serverSections = if (group.sections.isEmpty() && group.sectionEdits.shown.own.isEmpty()) null
                else layoutProxyHomeServerSections(
                    servers = pageServers,
                    sections = group.sections,
                    edits = group.sectionEdits.shown,
                    searching = query.isNotEmpty(),
                    expandedSectionIds = expandedSectionIds[group.id].orEmpty(),
                    selectedServerId = selectedServerId,
                ),
            )
        }
        return ProxyHomeCatalogProjection(
            servers = source.servers,
            groups = source.groups,
            sortMode = source.sortMode,
            query = query,
            selectedServerId = selectedServerId,
            collapsedGroupIds = collapsedGroupIds,
            expandedSectionIds = expandedSectionIds,
            processedServers = processedServers,
            pages = pages,
        ).also { catalogCache.value = it }
    }

    private fun sortServers(
        servers: List<ProxyServerSummary>,
        sortMode: ProxyHomeSortMode,
    ): List<ProxyServerSummary> = when (sortMode) {
        ProxyHomeSortMode.Default -> servers
        ProxyHomeSortMode.Name -> servers.sortedWith { a, b ->
            val keyA = a.sortKey ?: a.title
            val keyB = b.sortKey ?: b.title
            keyA.compareTo(keyB, ignoreCase = true)
        }
        // Servers of one protocol stay together, ordered by name inside it.
        ProxyHomeSortMode.Protocol -> servers.sortedWith { a, b ->
            a.protocol.compareTo(b.protocol, ignoreCase = true)
                .takeIf { it != 0 }
                ?: (a.sortKey ?: a.title).compareTo(b.sortKey ?: b.title, ignoreCase = true)
        }
        ProxyHomeSortMode.Latency -> servers.sortedWith { a, b ->
            val aGroup = a.latencySortGroup()
            val bGroup = b.latencySortGroup()
            compareValues(aGroup, bGroup)
                .takeIf { it != 0 }
                ?: (if (aGroup == SuccessfulLatencySortGroup) compareValues(a.latencyMs, b.latencyMs) else 0)
                    .takeIf { it != 0 }
                ?: (a.sortKey ?: a.title).compareTo(b.sortKey ?: b.title, ignoreCase = true)
        }
    }

    private fun ProxyServerSummary.latencySortGroup(): Int = when {
        latencyTesting -> TestingLatencySortGroup
        latencyError || latencyMs == null || latencyMs < 0 || isLatencyFailureText(latencyErrorText.orEmpty()) ->
            UnavailableLatencySortGroup
        else -> SuccessfulLatencySortGroup
    }

    private companion object {
        const val SuccessfulLatencySortGroup = 0
        const val TestingLatencySortGroup = 1
        const val UnavailableLatencySortGroup = 2
    }
}

/** Result of the catalog-dependent part of Home, kept while its inputs stay the same. */
internal class ProxyHomeCatalogProjection(
    val servers: List<ProxyServerSummary>,
    val groups: List<ProxyGroupSummary>,
    val sortMode: ProxyHomeSortMode,
    val query: String,
    val selectedServerId: String?,
    val collapsedGroupIds: Set<String>,
    val expandedSectionIds: Map<String, Map<String, Boolean>>,
    val processedServers: List<ProxyServerSummary>,
    val pages: List<ProxyHomePageUiState>,
) {
    fun matches(
        source: ProxyHomeInput,
        query: String,
        selectedServerId: String?,
        collapsedGroupIds: Set<String>,
        expandedSectionIds: Map<String, Map<String, Boolean>>,
    ): Boolean = sortMode == source.sortMode &&
        this.query == query &&
        this.selectedServerId == selectedServerId &&
        this.collapsedGroupIds == collapsedGroupIds &&
        this.expandedSectionIds == expandedSectionIds &&
        (servers === source.servers || servers == source.servers) &&
        (groups === source.groups || groups == source.groups)
}

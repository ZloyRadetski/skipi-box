// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import features.subscription.SubscriptionSection
import features.subscription.SubscriptionSectionEdits
import features.subscription.isSectionExpanded
import features.subscription.subscriptionServerNameMatches

/** One section of a subscription's servers as Home shows it. */
data class ProxyHomeServerSection(
    val id: String,
    val title: String,
    /** See [SubscriptionSection.icon]. */
    val icon: String,
    val servers: List<ProxyServerSummary>,
    val expanded: Boolean,
    /** The user's own section rather than the provider's. */
    val own: Boolean,
    val containsSelected: Boolean,
    /** How many of the servers in no section are shown above this section; more than there are means after them all. */
    val serversAbove: Int = Int.MAX_VALUE,
)

/** A subscription's servers split into the ones in no section and its sections, each placed among them. */
data class ProxyHomeServerSections(
    val ungrouped: List<ProxyServerSummary>,
    val sections: List<ProxyHomeServerSection>,
)

/**
 * Splits [servers] (already filtered and sorted) by the provider's [sections] with the user's [edits] applied:
 * hidden sections are left out, the user's titles, icons, order and own sections apply, and a server the user moved
 * is only in its chosen section, or in none. A server may be in several sections, except while [searching], when it
 * shows once and every section with a match is open. A section stands where the user put it among the servers in no
 * section, after them all by default. [expandedSectionIds] are the sections the user opened (true) or closed this
 * session; the rest are as the edits keep them. Null when no section has a server, so the list stays plain.
 */
fun layoutProxyHomeServerSections(
    servers: List<ProxyServerSummary>,
    sections: List<SubscriptionSection>,
    edits: SubscriptionSectionEdits,
    searching: Boolean,
    expandedSectionIds: Map<String, Boolean>,
    selectedServerId: String?,
): ProxyHomeServerSections? {
    val providerSections = sections.filter { it.id !in edits.hidden }
    val visible = (providerSections + edits.own).distinctBy(SubscriptionSection::id)
    if (visible.isEmpty() || servers.isEmpty()) return null
    val visibleIds = visible.mapTo(HashSet(), SubscriptionSection::id)
    val ownIds = edits.own.mapTo(HashSet(), SubscriptionSection::id)

    // A move counts when its section is still there: by id while the server keeps it, else by name.
    val serverIds = servers.mapTo(HashSet(), ProxyServerSummary::id)
    val movesById = HashMap<String, String>()
    val movesByName = HashMap<String, String>()
    for (move in edits.moves) {
        if (move.sectionId.isNotEmpty() && move.sectionId !in visibleIds) continue
        val id = move.serverId.toString()
        if (id in serverIds) movesById[id] = move.sectionId
        else movesByName.putIfAbsent(move.serverName.trim().lowercase(), move.sectionId)
    }

    val members = LinkedHashMap<String, MutableList<ProxyServerSummary>>()
    visible.forEach { members[it.id] = ArrayList() }
    val ungrouped = ArrayList<ProxyServerSummary>()
    for (server in servers) {
        val moved = movesById[server.id] ?: movesByName[server.title.trim().lowercase()]
        val sectionIds = when {
            moved != null -> listOfNotNull(moved.takeIf(String::isNotEmpty))
            else -> providerSections
                .filter { section -> section.servers.any { pattern -> subscriptionServerNameMatches(pattern, server.title) } }
                .map(SubscriptionSection::id)
        }
        val placed = if (searching) sectionIds.take(1) else sectionIds
        if (placed.isEmpty()) ungrouped += server else placed.forEach { members.getValue(it) += server }
    }

    val ordered = (
        edits.order.mapNotNull { id -> visible.firstOrNull { it.id == id } } + visible.filter { it.id !in edits.order }
        ).sortedBy { section -> placeAmong(edits.serversAbove[section.id], ungrouped.size) }
    val laidOut = ordered.mapNotNull { section ->
        val sectionServers = members.getValue(section.id)
        if (sectionServers.isEmpty()) return@mapNotNull null
        val look = edits.looks[section.id]
        ProxyHomeServerSection(
            id = section.id,
            title = look?.title?.takeIf(String::isNotBlank) ?: section.title,
            icon = look?.icon ?: section.icon,
            servers = sectionServers,
            expanded = searching || (expandedSectionIds[section.id] ?: edits.isSectionExpanded(section)),
            own = section.id in ownIds,
            containsSelected = selectedServerId != null && sectionServers.any { it.id == selectedServerId },
            serversAbove = placeAmong(edits.serversAbove[section.id], ungrouped.size),
        )
    }
    if (laidOut.isEmpty()) return null
    return ProxyHomeServerSections(ungrouped = ungrouped, sections = laidOut)
}

private fun placeAmong(serversAbove: Int?, ungroupedCount: Int): Int =
    (serversAbove ?: ungroupedCount).coerceIn(0, ungroupedCount)

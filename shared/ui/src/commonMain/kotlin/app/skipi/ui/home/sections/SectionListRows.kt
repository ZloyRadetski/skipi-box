// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home.sections

import app.skipi.app.home.ProxyHomeServerSection
import app.skipi.app.home.ProxyHomeServerSections
import app.skipi.app.home.ProxyServerSummary
import app.skipi.ui.home.ServerNeighbors

/** One row of a sectioned server list, with a key that stays unique when a server is in several sections. */
internal sealed interface SectionListRow {
    val key: String

    data class Server(val server: ProxyServerSummary, val sectionId: String?) : SectionListRow {
        override val key: String = if (sectionId == null) "server-${server.id}" else "section-$sectionId-server-${server.id}"
    }

    data class Header(val section: ProxyHomeServerSection) : SectionListRow {
        override val key: String = "section-${section.id}"
    }
}

/**
 * The servers in no section with each section's header among them where it stands, followed by its servers while it
 * is open.
 */
internal fun sectionListRows(layout: ProxyHomeServerSections): List<SectionListRow> =
    rowsOf(sectionDragKeys(layout), layout, openSections = true)

/** The keys of the rows that can change places while a section is dragged: servers in no section and headers. */
internal fun sectionDragKeys(layout: ProxyHomeServerSections): List<String> = buildList {
    var shown = 0
    for (section in layout.sections) {
        while (shown < minOf(section.serversAbove, layout.ungrouped.size)) {
            add(SectionListRow.Server(layout.ungrouped[shown++], sectionId = null).key)
        }
        add(SectionListRow.Header(section).key)
    }
    while (shown < layout.ungrouped.size) add(SectionListRow.Server(layout.ungrouped[shown++], sectionId = null).key)
}

/** The rows for [keys] while a section is dragged: every section shows closed, so only headers move. */
internal fun sectionDragRows(keys: List<String>, layout: ProxyHomeServerSections): List<SectionListRow> =
    rowsOf(keys, layout, openSections = false)

/**
 * Each section in the order of [keys] after a drop, with how many servers in no section are above it; null when it
 * follows them all, so servers the provider adds later stay above it.
 */
internal fun sectionArrangement(keys: List<String>, layout: ProxyHomeServerSections): List<Pair<String, Int?>> {
    val sectionsByKey = layout.sections.associateBy { SectionListRow.Header(it).key }
    val serverKeys = layout.ungrouped.mapTo(HashSet()) { SectionListRow.Server(it, sectionId = null).key }
    var above = 0
    return buildList {
        for (key in keys) {
            val section = sectionsByKey[key]
            if (section != null) add(section.id to above) else if (key in serverKeys) above++
        }
    }.map { (id, count) -> id to count.takeIf { it < layout.ungrouped.size } }
}

/** The servers next to [row] in its own part of [layout]: the servers in no section, or its section's. */
internal fun serverNeighbors(layout: ProxyHomeServerSections, row: SectionListRow.Server): ServerNeighbors {
    val part = if (row.sectionId == null) layout.ungrouped
    else layout.sections.firstOrNull { it.id == row.sectionId }?.servers.orEmpty()
    val index = part.indexOfFirst { it.id == row.server.id }
    // Pinned servers stay above the rest, so a trade across that line would change nothing.
    fun at(i: Int) = part.getOrNull(i)?.takeIf { index >= 0 && it.pinned == part[index].pinned }?.id
    return ServerNeighbors(above = at(index - 1), below = at(index + 1))
}

/** Which part of its section's block a row draws: the header opens it and the section's last server closes it. */
internal enum class SectionBlockPart { None, Top, Middle, Bottom, Single }

internal fun sectionBlockPart(rows: List<SectionListRow>, index: Int): SectionBlockPart {
    val row = rows[index]
    val nextInSection = rows.getOrNull(index + 1).let { it is SectionListRow.Server && it.sectionId != null }
    return when {
        row is SectionListRow.Header -> if (nextInSection) SectionBlockPart.Top else SectionBlockPart.Single
        row is SectionListRow.Server && row.sectionId != null ->
            if (nextInSection) SectionBlockPart.Middle else SectionBlockPart.Bottom
        else -> SectionBlockPart.None
    }
}

/** A dropped section shown as [shown] while the list is still [from], before the saved edits come back. */
internal class DroppedSections(val from: ProxyHomeServerSections, val shown: ProxyHomeServerSections)

/** [layout] with its sections as [arrangement] puts them, to show a drop before the saved edits come back. */
internal fun arrangedSections(layout: ProxyHomeServerSections, arrangement: List<Pair<String, Int?>>): ProxyHomeServerSections {
    val byId = layout.sections.associateBy { it.id }
    val placed = arrangement.mapNotNull { (id, above) ->
        byId[id]?.copy(serversAbove = above ?: layout.ungrouped.size)
    }
    val placedIds = placed.mapTo(HashSet()) { it.id }
    return layout.copy(sections = placed + layout.sections.filterNot { it.id in placedIds })
}

private fun rowsOf(keys: List<String>, layout: ProxyHomeServerSections, openSections: Boolean): List<SectionListRow> {
    val servers = layout.ungrouped.associateBy { SectionListRow.Server(it, sectionId = null).key }
    val sections = layout.sections.associateBy { SectionListRow.Header(it).key }
    return buildList {
        for (key in keys) {
            servers[key]?.let { add(SectionListRow.Server(it, sectionId = null)) }
            val section = sections[key] ?: continue
            if (openSections) {
                add(SectionListRow.Header(section))
                if (section.expanded) section.servers.forEach { add(SectionListRow.Server(it, sectionId = section.id)) }
            } else {
                add(SectionListRow.Header(section.copy(expanded = false)))
            }
        }
    }
}

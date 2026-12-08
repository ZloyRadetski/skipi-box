// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home.sections

import app.skipi.app.home.ProxyHomeServerSection
import features.subscription.SubscriptionSection
import features.subscription.SubscriptionSectionEdits
import features.subscription.withNewSection
import features.subscription.withSectionIcon
import features.subscription.withSectionTitle
import features.subscription.withServerMoved

/** The commands of a section's menu, by id; [edited] is whether the user changed this subscription's sections. */
internal fun sectionMenuActionIds(section: ProxyHomeServerSection, index: Int, count: Int, edited: Boolean): List<String> =
    buildList {
        // One editor holds both the title and the icon.
        add("edit")
        if (index > 0) add("move-up")
        if (index < count - 1) add("move-down")
        // The provider's section comes back with every refresh, so it is hidden; the user's own one is deleted.
        add(if (section.own) "delete" else "hide")
        if (edited) add("reset")
    }

/** A section a server can be moved to, as the user sees it. */
internal data class SectionTarget(val id: String, val title: String, val icon: String)

/**
 * Every section still shown, in the user's order and with their titles and icons, even one with no server yet:
 * an empty section is left off the list but can still take a server.
 */
internal fun sectionMoveTargets(sections: List<SubscriptionSection>, edits: SubscriptionSectionEdits): List<SectionTarget> {
    val visible = (sections.filter { it.id !in edits.hidden } + edits.own).distinctBy(SubscriptionSection::id)
    val ordered = edits.order.mapNotNull { id -> visible.firstOrNull { it.id == id } } + visible.filter { it.id !in edits.order }
    return ordered.map { section ->
        val look = edits.looks[section.id]
        SectionTarget(
            id = section.id,
            title = look?.title?.takeIf(String::isNotBlank) ?: section.title,
            icon = look?.icon ?: section.icon,
        )
    }
}

/**
 * The edits after the section editor is saved: a new section when [sectionId] is null, which takes the server
 * [serverId] at once when the editor was opened from that server's menu, or the changed title and icon of an
 * existing one. Null when the title is blank.
 */
internal fun sectionEditorResult(
    edits: SubscriptionSectionEdits,
    providerSections: List<SubscriptionSection>,
    sectionId: String?,
    title: String,
    icon: String,
    serverId: String?,
    serverName: String?,
): SubscriptionSectionEdits? {
    if (title.isBlank()) return null
    if (sectionId == null) {
        val (withSection, newId) = edits.withNewSection(title, icon, providerSections)
        val id = serverId?.toIntOrNull() ?: return withSection
        return withSection.withServerMoved(id, serverName.orEmpty(), newId)
    }
    val current = sectionMoveTargets(providerSections, edits).firstOrNull { it.id == sectionId } ?: return null
    var next = edits
    if (title.trim() != current.title) next = next.withSectionTitle(sectionId, title)
    if (icon.trim() != current.icon) next = next.withSectionIcon(sectionId, icon)
    return next
}

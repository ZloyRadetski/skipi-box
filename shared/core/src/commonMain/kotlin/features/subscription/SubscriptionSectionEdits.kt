// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The user's changes to one subscription's sections, kept apart from the provider's so a refresh never loses them.
 */
@Serializable
data class SubscriptionSectionEdits(
    /** The user's own sections; their servers are the ones [moves] put there. */
    val own: List<SubscriptionSection> = emptyList(),
    /** New titles and icons of the provider's sections, by section id. */
    val looks: Map<String, SubscriptionSectionLook> = emptyMap(),
    /** Provider sections the user hid. */
    val hidden: Set<String> = emptySet(),
    /** Section ids in the user's order; sections not listed follow in their own order. */
    val order: List<String> = emptyList(),
    /** Servers the user put in one section, or in none (an empty [SubscriptionServerMove.sectionId]). */
    val moves: List<SubscriptionServerMove> = emptyList(),
    /**
     * Where a section stands among the servers in no section: how many of them are above it. A section not listed,
     * or with more than there are, follows them all.
     */
    val serversAbove: Map<String, Int> = emptyMap(),
    /** Sections the user left open (true) or closed (false); the rest are as their [SubscriptionSection.collapsed]. */
    val expanded: Map<String, Boolean> = emptyMap(),
    /**
     * The sections show as the provider sends them and cannot be changed; only which are open is the user's. A
     * setting of the subscription, kept here so it travels wherever the changes do. On unless turned off.
     */
    val followProvider: Boolean = true,
) {
    val isEmpty: Boolean
        get() = own.isEmpty() && looks.isEmpty() && hidden.isEmpty() && order.isEmpty() && moves.isEmpty() &&
            serversAbove.isEmpty() && expanded.isEmpty() && followProvider
}

/** The changes that apply on screen: while the provider's layout is followed, only which sections are open. */
val SubscriptionSectionEdits.shown: SubscriptionSectionEdits
    get() = if (followProvider) SubscriptionSectionEdits(expanded = expanded) else this

/**
 * The provider's layout followed, or not. Turning it on deletes the user's changes and own sections, all but which
 * sections are open; turning it off keeps whatever is stored, so changes hidden while it was on come back.
 */
fun SubscriptionSectionEdits.withFollowProvider(on: Boolean): SubscriptionSectionEdits = when {
    !on -> copy(followProvider = false)
    followProvider -> this
    else -> SubscriptionSectionEdits(expanded = expanded)
}

@Serializable
data class SubscriptionSectionLook(
    val title: String? = null,
    val icon: String? = null,
)

/**
 * A server the user placed. [serverId] stays the same across refreshes while the server does; [serverName] finds it
 * again when a refresh gave it a new id.
 */
@Serializable
data class SubscriptionServerMove(
    val serverId: Int,
    val serverName: String,
    /** The section the server is now only in; empty for none. */
    val sectionId: String,
)

/** [edits] as stored with their subscription; empty text for none. */
fun encodeStoredSubscriptionSectionEdits(edits: SubscriptionSectionEdits): String =
    if (edits.isEmpty) "" else EditsJson.encodeToString(SubscriptionSectionEdits.serializer(), edits)

/** Edits stored by [encodeStoredSubscriptionSectionEdits]; none when the text is empty or unreadable. */
fun decodeStoredSubscriptionSectionEdits(text: String): SubscriptionSectionEdits {
    if (text.isBlank()) return SubscriptionSectionEdits()
    return runCatching { EditsJson.decodeFromString(SubscriptionSectionEdits.serializer(), text) }
        .getOrDefault(SubscriptionSectionEdits())
}

private val EditsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

/** The server is now only in [sectionId], or in no section when it is empty; an earlier move of it is replaced. */
fun SubscriptionSectionEdits.withServerMoved(serverId: Int, serverName: String, sectionId: String): SubscriptionSectionEdits =
    copy(moves = moves.filterNot { it.serverId == serverId } + SubscriptionServerMove(serverId, serverName, sectionId))

/** A new section of the user's, open at first, and its id. */
fun SubscriptionSectionEdits.withNewSection(
    title: String,
    icon: String,
    providerSections: List<SubscriptionSection>,
): Pair<SubscriptionSectionEdits, String> {
    val taken = (own + providerSections).mapTo(HashSet(), SubscriptionSection::id)
    var number = 1
    while ("$OwnSectionIdPrefix$number" in taken) number++
    val id = "$OwnSectionIdPrefix$number"
    val section = SubscriptionSection(
        id = id,
        title = title.trim().take(SubscriptionSectionLimits.MaxTitleLength),
        icon = icon.trim(),
        collapsed = false,
    )
    return copy(own = own + section) to id
}

fun SubscriptionSectionEdits.withSectionTitle(sectionId: String, title: String): SubscriptionSectionEdits {
    val cleaned = title.trim().take(SubscriptionSectionLimits.MaxTitleLength)
    if (cleaned.isEmpty()) return this
    if (own.any { it.id == sectionId }) return copy(own = own.map { if (it.id == sectionId) it.copy(title = cleaned) else it })
    val look = looks[sectionId] ?: SubscriptionSectionLook()
    return copy(looks = looks + (sectionId to look.copy(title = cleaned)))
}

fun SubscriptionSectionEdits.withSectionIcon(sectionId: String, icon: String): SubscriptionSectionEdits {
    val cleaned = icon.trim()
    if (own.any { it.id == sectionId }) return copy(own = own.map { if (it.id == sectionId) it.copy(icon = cleaned) else it })
    val look = looks[sectionId] ?: SubscriptionSectionLook()
    return copy(looks = looks + (sectionId to look.copy(icon = cleaned)))
}

/**
 * Swaps a section with its neighbour in [shownOrder], the order sections are shown in, places among the servers
 * included; the result is kept whole.
 */
fun SubscriptionSectionEdits.withSectionMoved(shownOrder: List<String>, sectionId: String, offset: Int): SubscriptionSectionEdits {
    val from = shownOrder.indexOf(sectionId)
    val to = from + offset
    if (from < 0 || to !in shownOrder.indices) return this
    val next = shownOrder.toMutableList()
    next[from] = next[to].also { next[to] = next[from] }
    val other = shownOrder[to]
    val places = serversAbove - sectionId - other
    val swapped = places +
        listOfNotNull(serversAbove[other]?.let { sectionId to it }, serversAbove[sectionId]?.let { other to it })
    return copy(order = next, serversAbove = swapped)
}

/**
 * The sections as the user arranged them: [placed] in the order shown, each with how many servers in no section
 * are above it, or null for after them all. Sections not shown keep their place after these.
 */
fun SubscriptionSectionEdits.withSectionsArranged(placed: List<Pair<String, Int?>>): SubscriptionSectionEdits {
    val ids = placed.map { it.first }
    val placedIds = ids.toHashSet()
    return copy(
        order = ids + order.filterNot { it in placedIds },
        serversAbove = serversAbove.filterKeys { it !in placedIds } +
            placed.mapNotNull { (id, above) -> above?.let { id to it.coerceAtLeast(0) } },
    )
}

/** The section is left open or closed. */
fun SubscriptionSectionEdits.withSectionExpanded(sectionId: String, open: Boolean): SubscriptionSectionEdits =
    copy(expanded = expanded + (sectionId to open))

/** Whether [section] shows open: as the user left it, else as its provider or its maker says. */
fun SubscriptionSectionEdits.isSectionExpanded(section: SubscriptionSection): Boolean =
    expanded[section.id] ?: !section.collapsed

/** Deletes one of the user's sections, or hides one of the provider's, with every move into it. */
fun SubscriptionSectionEdits.withSectionRemoved(sectionId: String): SubscriptionSectionEdits {
    val withoutMoves = copy(
        moves = moves.filterNot { it.sectionId == sectionId },
        order = order - sectionId,
        looks = looks - sectionId,
        serversAbove = serversAbove - sectionId,
        expanded = expanded - sectionId,
    )
    return if (own.any { it.id == sectionId }) withoutMoves.copy(own = own.filterNot { it.id == sectionId })
    else withoutMoves.copy(hidden = hidden + sectionId)
}

private const val OwnSectionIdPrefix = "own-"

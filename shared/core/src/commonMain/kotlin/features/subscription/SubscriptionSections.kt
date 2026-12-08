// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * A named part of one subscription's server list, shown as a collapsible block under the servers that are in none.
 * It is only a look: it changes nothing about how a server connects.
 */
@Serializable
data class SubscriptionSection(
    val id: String,
    val title: String,
    /** A name of the app's icon set, `flag:xx`, an emoji or a `data:image/...;base64,` picture; empty for the default. */
    val icon: String = "",
    val collapsed: Boolean = true,
    /** Server names or patterns with `*`, see [subscriptionServerNameMatches]. A server may be in several sections. */
    val servers: List<String> = emptyList(),
)

object SubscriptionSectionLimits {
    const val MaxManifestLength = 64 * 1024
    const val MaxSections = 50
    const val MaxTitleLength = 64
    const val MaxIconLength = 12 * 1024
    const val MaxServersPerSection = 2_000
    const val MaxServerPatternLength = 256
}

/**
 * The sections a provider's manifest names, or null when [manifest] is not one. A manifest is `{"sections": [...]}`
 * or the bare array; each section has a `title` and may have `id`, `icon`, `collapsed` and `servers` (a list of names
 * or patterns, or one string). Untitled sections are skipped; oversized values are cut to [SubscriptionSectionLimits].
 */
fun parseSubscriptionSections(manifest: String): List<SubscriptionSection>? {
    val text = manifest.trim()
    if (text.isEmpty() || text.length > SubscriptionSectionLimits.MaxManifestLength) return null
    val root = runCatching { SectionsJson.parseToJsonElement(text) }.getOrNull() ?: return null
    val entries = when (root) {
        is JsonArray -> root
        is JsonObject -> root["sections"] as? JsonArray ?: return null
        else -> return null
    }
    val usedIds = HashSet<String>()
    val sections = ArrayList<SubscriptionSection>()
    for (entry in entries) {
        if (sections.size == SubscriptionSectionLimits.MaxSections) break
        val section = entry as? JsonObject ?: continue
        val title = section.string("title")?.trim()?.take(SubscriptionSectionLimits.MaxTitleLength)
            ?.takeIf(String::isNotBlank) ?: continue
        val wantedId = (section.string("id")?.trim()?.takeIf(String::isNotEmpty) ?: title).lowercase()
        val id = uniqueSectionId(wantedId, usedIds)
        val icon = section.string("icon")?.trim()
            ?.takeIf { it.length <= SubscriptionSectionLimits.MaxIconLength }
            .orEmpty()
        val collapsed = (section["collapsed"] as? JsonPrimitive)?.booleanOrNull ?: true
        val servers = when (val value = section["servers"]) {
            is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
            is JsonPrimitive -> listOfNotNull(value.takeIf(JsonPrimitive::isString)?.content)
            else -> emptyList()
        }
            .map(String::trim)
            .filter { it.isNotEmpty() && it.length <= SubscriptionSectionLimits.MaxServerPatternLength }
            .distinct()
            .take(SubscriptionSectionLimits.MaxServersPerSection)
        sections += SubscriptionSection(id = id, title = title, icon = icon, collapsed = collapsed, servers = servers)
    }
    return sections
}

/**
 * Whether a server called [name] is one [pattern] names: the same text ignoring case and outer spaces, where `*`
 * stands for any text. No other character is special.
 */
fun subscriptionServerNameMatches(pattern: String, name: String): Boolean {
    val p = pattern.trim().lowercase()
    val n = name.trim().lowercase()
    if (p.isEmpty()) return false
    if ('*' !in p) return p == n
    // Greedy wildcard match with one backtrack point: linear in practice, never exponential.
    var pi = 0
    var ni = 0
    var starAt = -1
    var resumeAt = 0
    while (ni < n.length) {
        when {
            pi < p.length && p[pi] == '*' -> {
                starAt = pi++
                resumeAt = ni
            }
            pi < p.length && p[pi] == n[ni] -> {
                pi++
                ni++
            }
            starAt >= 0 -> {
                pi = starAt + 1
                ni = ++resumeAt
            }
            else -> return false
        }
    }
    while (pi < p.length && p[pi] == '*') pi++
    return pi == p.length
}

/** [sections] as stored with their subscription; empty text for none. */
fun encodeStoredSubscriptionSections(sections: List<SubscriptionSection>): String =
    if (sections.isEmpty()) "" else SectionsJson.encodeToString(SectionListSerializer, sections)

/** Sections stored by [encodeStoredSubscriptionSections]; none when the text is empty or unreadable. */
fun decodeStoredSubscriptionSections(text: String): List<SubscriptionSection> {
    if (text.isBlank()) return emptyList()
    return runCatching { SectionsJson.decodeFromString(SectionListSerializer, text) }.getOrDefault(emptyList())
}

internal const val SkipiSectionsHeader = "skipi-sections"

private fun uniqueSectionId(wanted: String, used: MutableSet<String>): String {
    var id = wanted
    var suffix = 2
    while (!used.add(id)) id = "$wanted-${suffix++}"
    return id
}

private fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content

private val SectionListSerializer = ListSerializer(SubscriptionSection.serializer())

private val SectionsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

/**
 * A leading emoji of a group name as its section's icon: `🇩🇪 Germany` gives `flag:de` and `Germany`, `🎮 Games` gives
 * `🎮` and `Games`. A name without one keeps its whole text and an empty icon.
 */
fun splitLeadingSectionIcon(name: String): Pair<String, String> {
    val trimmed = name.trim()
    val token = trimmed.substringBefore(' ')
    val rest = trimmed.substringAfter(' ', missingDelimiterValue = "").trim()
    val isSymbol = token.isNotEmpty() && token.none(Char::isLetterOrDigit) &&
        token.any { it.isSurrogate() || it.code >= 0x2000 }
    if (rest.isEmpty() || !isSymbol) return "" to trimmed
    return (regionalFlagCode(token)?.let { "flag:$it" } ?: token) to rest
}

private fun regionalFlagCode(token: String): String? {
    if (token.length != 4 || !token[0].isHighSurrogate() || !token[2].isHighSurrogate()) return null
    val letters = listOf(0, 2).map { index ->
        val codePoint = 0x10000 + ((token[index].code - 0xD800) shl 10) + (token[index + 1].code - 0xDC00)
        if (codePoint !in 0x1F1E6..0x1F1FF) return null
        'a' + (codePoint - 0x1F1E6)
    }
    return letters.joinToString("")
}

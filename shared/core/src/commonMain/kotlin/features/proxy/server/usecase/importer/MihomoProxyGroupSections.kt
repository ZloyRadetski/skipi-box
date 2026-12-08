// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.subscription.SubscriptionSection
import features.subscription.SubscriptionSectionLimits
import features.subscription.splitLeadingSectionIcon

/**
 * The sections a Mihomo document's `proxy-groups` describe, for a provider that sent no sections manifest. A group
 * becomes a section when it lists some, but not all, of the document's servers, directly or through `use` (with its
 * `filter`). Groups of other groups, of every server, and relay chains are not sections. Null when none qualifies.
 */
internal fun mihomoProxyGroupSections(
    groups: List<MihomoYamlMap>,
    serverNames: List<String>,
    providerServerNames: Map<String, List<String>>,
): List<SubscriptionSection>? {
    if (groups.isEmpty() || serverNames.isEmpty()) return null
    val allNames = serverNames.toSet()
    val usedIds = HashSet<String>()
    val sections = ArrayList<SubscriptionSection>()
    for (group in groups) {
        if (sections.size == SubscriptionSectionLimits.MaxSections) break
        val name = group.string("name")?.trim()?.takeIf(String::isNotEmpty) ?: continue
        if (group.string("type").orEmpty().lowercase() !in SectionGroupTypes) continue
        val filter = group.string("filter")?.let { pattern ->
            runCatching { Regex(pattern) }.getOrNull() ?: continue
        }
        val members = LinkedHashSet<String>()
        group["proxies"].asList().orEmpty()
            .mapNotNull { it.scalarString()?.trim() }
            .filterTo(members) { it in allNames }
        group["use"].asList().orEmpty()
            .mapNotNull { it.scalarString()?.trim() }
            .forEach { provider ->
                providerServerNames[provider].orEmpty()
                    .filterTo(members) { serverName -> filter == null || filter.containsMatchIn(serverName) }
            }
        if (members.isEmpty() || members.containsAll(allNames)) continue
        val (icon, title) = splitLeadingSectionIcon(name)
        var id = name.lowercase()
        var suffix = 2
        while (!usedIds.add(id)) id = "${name.lowercase()}-${suffix++}"
        sections += SubscriptionSection(
            id = id,
            title = title.take(SubscriptionSectionLimits.MaxTitleLength),
            icon = icon,
            servers = members.take(SubscriptionSectionLimits.MaxServersPerSection),
        )
    }
    return sections.takeIf(List<SubscriptionSection>::isNotEmpty)
}

private val SectionGroupTypes = setOf("select", "url-test", "fallback", "load-balance")

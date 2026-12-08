// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools.reachability

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the user changed in the checker. Built-in entries (services and list sites) can only be switched off, by
 * id or address; [custom] holds the user's own addresses in their [CheckAddress.key] form.
 */
@Serializable
data class CheckerSettings(
    /** Chosen by the user; null until then, and the country of the direct address is used. */
    val country: CheckerCountry? = null,
    val disabled: Set<String> = emptySet(),
    val custom: List<String> = emptyList(),
    /** The services the last server search looked for. */
    val searchServices: Set<String> = emptySet(),
    /** The servers (by id) the user picked one by one for the server search. */
    val searchServers: Set<Int> = emptySet(),
    /** Where the server search looked last: a scope id of the search screen; null until a search ran. */
    val searchScope: String? = null,
    /** Sites (list addresses or own ones) shown as tiles beside the services, in the order they were pinned. */
    val pinned: List<String> = emptyList(),
    /** Services (by id) the user unpinned: their tiles are gone, they are still checked and can be searched for. */
    val unpinnedServices: Set<String> = emptySet(),
    /** The user's changes to the control sites, kept apart for each country's list. */
    val sites: Map<CheckerCountry, CountrySites> = emptyMap(),
) {
    /** Adds [input] to a group of [country]'s control sites; null when it names nothing that can be checked. */
    fun withSite(country: CheckerCountry, group: ControlGroup, input: String): CheckerSettings? {
        val key = CheckAddress.parse(input)?.key ?: return null
        val edits = sites[country] ?: CountrySites()
        val next = if (key in edits.removed) {
            // A built-in site taken out before: it comes back in its place.
            edits.copy(removed = edits.removed - key)
        } else {
            val inGroup = edits.added[group].orEmpty()
            if (key in inGroup) edits else edits.copy(added = edits.added + (group to inGroup + key))
        }
        return withSites(country, next)
    }

    /** Takes [site] (a list entry or one the user added) out of [country]'s control sites. */
    fun withoutSite(country: CheckerCountry, site: String): CheckerSettings {
        val key = CheckAddress.parse(site)?.key ?: site
        val edits = sites[country] ?: CountrySites()
        val added = edits.added.mapValues { (_, list) -> list - key }.filterValues { it.isNotEmpty() }
        val wasAdded = edits.added.values.any { key in it }
        return withSites(country, CountrySites(added, if (wasAdded) edits.removed else edits.removed + key))
    }

    /** [list] as the user edited it: removed sites left out, added ones after the built-in ones of their group. */
    fun edit(list: CountryList): CountryList {
        val edits = sites[list.country] ?: return list
        fun group(group: ControlGroup) = (list.sites(group) + edits.added[group].orEmpty())
            .filter { (CheckAddress.parse(it)?.key ?: it) !in edits.removed }
            .distinctBy { CheckAddress.parse(it)?.key ?: it }
        return list.copy(local = group(ControlGroup.Local), foreign = group(ControlGroup.Foreign), blocked = group(ControlGroup.Blocked))
    }

    private fun withSites(country: CheckerCountry, edits: CountrySites): CheckerSettings =
        copy(sites = if (edits == CountrySites()) sites - country else sites + (country to edits))

    fun withPinned(site: String, pinned: Boolean): CheckerSettings = when {
        pinned && site !in this.pinned -> copy(pinned = this.pinned + site)
        !pinned -> copy(pinned = this.pinned - site)
        else -> this
    }

    fun isPinned(site: String): Boolean = site in pinned

    fun withServicePinned(id: String, pinned: Boolean): CheckerSettings =
        copy(unpinnedServices = if (pinned) unpinnedServices - id else unpinnedServices + id)

    fun isServicePinned(id: String): Boolean = id !in unpinnedServices

    /** Adds [input]; null when it names nothing that can be checked. */
    fun withCustom(input: String): CheckerSettings? {
        val key = CheckAddress.parse(input)?.key ?: return null
        return if (key in custom) this else copy(custom = custom + key)
    }

    /**
     * Adds a web address typed in the server search to the own addresses and chooses it for the search; null when it
     * is not a web address (a server can only be asked about those).
     */
    fun withSearchAddress(input: String): CheckerSettings? {
        val web = CheckAddress.parse(input) as? CheckAddress.Web ?: return null
        val added = withCustom(web.key) ?: return null
        return added.copy(searchServices = searchServices + web.key)
    }

    fun withoutCustom(key: String): CheckerSettings =
        copy(custom = custom - key, disabled = disabled - key, pinned = pinned - key, searchServices = searchServices - key)

    fun withEnabled(id: String, enabled: Boolean): CheckerSettings =
        copy(disabled = if (enabled) disabled - id else disabled + id)

    fun isEnabled(id: String): Boolean = id !in disabled

    /** Back to the built-in lists; the chosen country stays. */
    fun reset(): CheckerSettings = CheckerSettings(country = country)

    fun encode(): String = Codec.encodeToString(serializer(), this)

    companion object {
        private val Codec = Json { ignoreUnknownKeys = true }

        fun decode(text: String): CheckerSettings =
            if (text.isBlank()) CheckerSettings() else runCatching { Codec.decodeFromString(serializer(), text) }.getOrDefault(CheckerSettings())
    }
}

/** Changes to one country's control sites: addresses added to a group, and list entries taken out (by key). */
@Serializable
data class CountrySites(
    val added: Map<ControlGroup, List<String>> = emptyMap(),
    val removed: Set<String> = emptySet(),
)

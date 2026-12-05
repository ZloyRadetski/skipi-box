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
) {
    /** Adds [input]; null when it names nothing that can be checked. */
    fun withCustom(input: String): CheckerSettings? {
        val key = CheckAddress.parse(input)?.key ?: return null
        return if (key in custom) this else copy(custom = custom + key)
    }

    fun withoutCustom(key: String): CheckerSettings = copy(custom = custom - key, disabled = disabled - key)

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

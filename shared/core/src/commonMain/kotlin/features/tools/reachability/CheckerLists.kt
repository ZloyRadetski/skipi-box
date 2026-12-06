// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools.reachability

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** A list file: a newer [version] replaces an older one, whether bundled or downloaded. */
sealed interface CheckerList {
    val version: Int
}

data class ServiceList(override val version: Int, val services: List<CheckerService>) : CheckerList

data class CountryList(
    override val version: Int,
    val country: CheckerCountry,
    val local: List<String>,
    val foreign: List<String>,
    val blocked: List<String>,
) : CheckerList {
    fun sites(group: ControlGroup): List<String> = when (group) {
        ControlGroup.Local -> local
        ControlGroup.Foreign -> foreign
        ControlGroup.Blocked -> blocked
    }
}

/**
 * The list files of the repository's `checker-lists` folder: `services.json` and one file per country. Unknown
 * fields are ignored so older apps read newer files; entries that cannot be checked are dropped.
 */
object CheckerLists {
    const val ServicesFile = "services.json"

    fun countryFile(country: CheckerCountry): String = "${country.code}.json"

    fun parseServices(text: String): ServiceList? {
        val root = parseObject(text) ?: return null
        val version = root.int("version") ?: return null
        val services = (root["services"] as? JsonArray).orEmpty().mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val id = item.string("id")?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val url = item.string("url")?.takeIf { CheckAddress.parse(it) is CheckAddress.Web } ?: return@mapNotNull null
            CheckerService(
                id = id,
                name = item.string("name")?.takeIf(String::isNotBlank) ?: id,
                url = url,
                unavailableMarkers = item.strings("unavailableMarkers"),
                searchUrl = item.string("searchUrl")?.takeIf { CheckAddress.parse(it) is CheckAddress.Web },
            )
        }.distinctBy { it.id }
        return if (services.isEmpty()) null else ServiceList(version, services)
    }

    fun parseCountry(text: String): CountryList? {
        val root = parseObject(text) ?: return null
        val version = root.int("version") ?: return null
        val country = CheckerCountry.fromIsoCode(root.string("country")) ?: return null
        fun sites(name: String) = root.strings(name).filter { CheckAddress.parse(it) != null }.distinct()
        return CountryList(version, country, sites("local"), sites("foreign"), sites("blocked"))
    }

    /** The list to use of a bundled or saved [current] and a [candidate] that may have arrived. */
    fun <T : CheckerList> newer(current: T, candidate: T?): T =
        if (candidate != null && candidate.version > current.version) candidate else current

    private fun parseObject(text: String): JsonObject? =
        runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()

    private fun JsonObject.string(name: String): String? = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.int(name: String): Int? = (get(name) as? JsonPrimitive)?.intOrNull

    private fun JsonObject.strings(name: String): List<String> =
        runCatching { get(name)?.jsonArray.orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content } }
            .getOrDefault(emptyList())
}

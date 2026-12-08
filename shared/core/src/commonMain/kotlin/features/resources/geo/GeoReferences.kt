// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import engine.xray.XrayGeoRuleValidator
import engine.xray.isPlainResourceFileName
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One category a rule reads: [code] (lowercase) of the geo file [fileName]. */
data class GeoReference(val fileName: String, val code: String)

/**
 * The categories an Xray config reads, by file: every `geosite:`, `geoip:` and `ext:` value anywhere in it (routing
 * rules, DNS servers, DNS hosts' keys). Codes are lowercase, without a `!` negation or an `@attribute`.
 */
fun geoReferencesOf(xrayConfigJson: String): Map<String, Set<String>> {
    val references = LinkedHashMap<String, MutableSet<String>>()
    fun visit(element: JsonElement) {
        when (element) {
            is JsonObject -> element.forEach { (key, value) ->
                geoReferenceOf(key)?.let { references.getOrPut(it.fileName, ::LinkedHashSet) += it.code }
                visit(value)
            }
            is JsonArray -> element.forEach(::visit)
            is JsonPrimitive -> if (element.isString) {
                geoReferenceOf(element.content)?.let { references.getOrPut(it.fileName, ::LinkedHashSet) += it.code }
            }
        }
    }
    visit(Json.parseToJsonElement(xrayConfigJson))
    return references
}

/**
 * The categories a profile's own config names, by file: a SKIPI config's rules (`GEOSITE,category-ru,DIRECT`, also
 * inside logical rules) and any `geosite:`/`geoip:`/`ext:` value in it, or the values of a JSON one. Commented-out
 * lines name nothing. Used to cut a profile's files ahead of Connect, so a category missed here is cut at Connect.
 */
fun geoReferencesInProfileConfig(text: String): Map<String, Set<String>> {
    val trimmed = text.trim()
    if (trimmed.startsWith("{")) runCatching { return geoReferencesOf(trimmed) }
    val references = LinkedHashMap<String, MutableSet<String>>()
    fun add(value: String) {
        geoReferenceOf(value)?.let { references.getOrPut(it.fileName, ::LinkedHashSet) += it.code }
    }
    for (rawLine in text.lineSequence()) {
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith("#") || line.startsWith("//") || line.startsWith(";")) continue
        for (match in ProfileRuleGeoPattern.findAll(line)) {
            val value = match.groupValues[2].trim()
            val prefixed = when {
                value.startsWith("ext:", ignoreCase = true) || value.startsWith("geosite:", ignoreCase = true) ||
                    value.startsWith("geoip:", ignoreCase = true) -> value
                match.groupValues[1].equals("GEOSITE", ignoreCase = true) -> "geosite:$value"
                else -> "geoip:$value"
            }
            add(prefixed)
        }
        line.split(ProfileTokenSeparators).forEach(::add)
    }
    return references
}

// `GEOSITE,<value>` and `GEOIP,<value>` wherever they stand in a rule line, logical rules included.
private val ProfileRuleGeoPattern = Regex("""\b(GEOSITE|GEOIP)\s*,\s*([^,()\s]+)""", RegexOption.IGNORE_CASE)
private val ProfileTokenSeparators = Regex("""[\s,;=()\[\]{}"']+""")

/** The category [value] reads, or null when it reads none or names something other than a plain file of the folder. */
fun geoReferenceOf(value: String): GeoReference? {
    val trimmed = value.trim()
    val (fileName, rawCode) = when {
        trimmed.startsWith(GeoSitePrefix, ignoreCase = true) ->
            XrayGeoRuleValidator.DefaultGeoSiteFileName to trimmed.substring(GeoSitePrefix.length)
        trimmed.startsWith(GeoIpPrefix, ignoreCase = true) ->
            XrayGeoRuleValidator.DefaultGeoIpFileName to trimmed.substring(GeoIpPrefix.length)
        trimmed.startsWith(ExternalPrefix, ignoreCase = true) -> {
            val payload = trimmed.substring(ExternalPrefix.length)
            val separator = payload.indexOf(':')
            if (separator <= 0) return null
            val file = payload.substring(0, separator).trim()
            if (!file.isPlainResourceFileName()) return null
            val withExtension = if (file.endsWith(".dat", ignoreCase = true)) file else "$file.dat"
            withExtension to payload.substring(separator + 1)
        }
        else -> return null
    }
    // Only `ext:` names a file: `geosite:../x:y` must not pick a path.
    if (':' in rawCode) return null
    val code = rawCode.trim().removePrefix("!").substringBefore('@').trim().lowercase()
    if (code.isEmpty()) return null
    return GeoReference(fileName, code)
}

private const val GeoSitePrefix = "geosite:"
private const val GeoIpPrefix = "geoip:"
private const val ExternalPrefix = "ext:"

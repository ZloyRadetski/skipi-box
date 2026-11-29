// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** RFC 9110 token characters: what the core's httpguts.ValidHeaderFieldName accepts. */
private val HeaderNameRegex = Regex("^[!#$%&'*+\\-.^_`|~0-9A-Za-z]+$")

/**
 * Extra request headers: a JSON object of strings. [reservedNames] (lower case) are set by the core itself, and
 * [credentialsHeader] is refused because the user and password already fill it.
 */
internal fun MutableList<ProxyServerValidationIssue>.validateHttpHeaderJsonObject(
    headers: String,
    fieldName: String,
    reservedNames: Set<String>,
    credentialsHeader: String?,
) {
    if (headers.isBlank()) return
    val parsed = runCatching { Json.parseToJsonElement(headers.trim()) }.getOrNull() as? JsonObject
    if (parsed == null) {
        addIssue(ProxyServerValidationError.JsonObjectRequired, fieldName)
        return
    }
    parsed.forEach { (name, element) ->
        val value = (element as? JsonPrimitive)?.takeIf { it.isString }?.content
        // httpguts.ValidHeaderFieldValue: no control characters except tab, and no DEL
        val valueOk = value != null && value.all { it == '\t' || (it.code >= 0x20 && it.code != 0x7f) }
        when {
            !HeaderNameRegex.matches(name) || !valueOk -> addIssue(ProxyServerValidationError.UnsupportedValue, name)
            name.lowercase() in reservedNames -> addIssue(ProxyServerValidationError.UnsupportedValue, name)
            name.equals(credentialsHeader, ignoreCase = true) ->
                addIssue(ProxyServerValidationError.UnsupportedValue, name)
        }
    }
}

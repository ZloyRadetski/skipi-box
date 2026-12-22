// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** [configJson] is the refused configuration without the balancer member [refusedTag]. */
data class XrayConfigWithoutMember(val refusedTag: String, val configJson: String)

/**
 * Xray loads a configuration whole: one outbound it cannot build ("failed to build outbound config with tag X")
 * stops a balancer of any size. When [error] names a balancer member and other members remain, the same
 * configuration without it; null for every other error, which then is the caller's to report.
 */
fun xrayConfigWithoutRefusedMember(configJson: String, error: String): XrayConfigWithoutMember? {
    if (RefusedOutboundMarker !in error) return null
    val config = runCatching { Json.parseToJsonElement(configJson) }.getOrNull() as? JsonObject ?: return null
    val outbounds = config["outbounds"] as? JsonArray ?: return null
    val tags = outbounds.mapNotNull { it.text("tag") }
    val refused = tags.firstOrNull(error::namesRefusedOutbound) ?: return null

    val balancer = ((config["routing"] as? JsonObject)?.get("balancers") as? JsonArray).orEmpty()
        .firstOrNull { it.selects(refused) } ?: return null
    val remaining = tags.filter { it != refused && balancer.selects(it) }
    val fallback = balancer.text("fallbackTag")
    val replacement = remaining.firstOrNull { it == fallback } ?: remaining.firstOrNull() ?: return null

    val withoutMember = JsonObject(config + ("outbounds" to JsonArray(outbounds.filter { it.text("tag") != refused })))
    // Only its fallback, or a rule that names it, can still point at the member.
    return XrayConfigWithoutMember(refused, withoutMember.replacingText(refused, replacement).toString())
}

private const val RefusedOutboundMarker = "failed to build outbound config with tag "

/** The whole tag must match: "proxy-policy-1" is not named by an error about "proxy-policy-12". */
private fun String.namesRefusedOutbound(tag: String): Boolean {
    val named = substringAfter(RefusedOutboundMarker)
    return named.startsWith(tag) && named.getOrNull(tag.length).let { it == null || it.isWhitespace() || it == '>' }
}

private fun JsonElement.text(key: String): String? = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull

private fun JsonElement.selects(tag: String): Boolean = ((this as? JsonObject)?.get("selector") as? JsonArray).orEmpty()
    .any { selector -> (selector as? JsonPrimitive)?.contentOrNull?.let(tag::startsWith) == true }

private fun JsonElement.replacingText(old: String, new: String): JsonElement = when (this) {
    is JsonObject -> JsonObject(mapValues { (_, value) -> value.replacingText(old, new) })
    is JsonArray -> JsonArray(map { it.replacingText(old, new) })
    is JsonPrimitive -> if (isString && content == old) JsonPrimitive(new) else this
}

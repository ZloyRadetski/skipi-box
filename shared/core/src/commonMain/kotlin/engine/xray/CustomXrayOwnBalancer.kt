// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull

/**
 * The balancer a raw server sends everything to that no rule of its own took, or null when that is a plain outbound.
 * For such a server "proxy" means this balancer: its first outbound alone would lose the other servers.
 */
internal fun JsonObject.ownDefaultBalancerTag(): String? {
    val routing = objectValue("routing") ?: return null
    val tag = routing.objects("rules").firstOrNull { it.takesEverything() }?.stringValue("balancerTag") ?: return null
    return tag.takeIf { routing.objects("balancers").any { balancer -> balancer.stringValue("tag") == tag } }
}

/** The raw server's rules for what its own loopback outbounds send back: the way from a balancer to its reserve. */
internal fun JsonObject.ownLoopbackRules(): List<JsonObject> {
    val loops = objects("outbounds")
        .filter { it.stringValue("protocol").equals("loopback", ignoreCase = true) }
        .mapNotNull { it.objectValue("settings")?.stringValue("inboundTag") }
        .toSet()
    return objectValue("routing")?.objects("rules").orEmpty().filter { rule ->
        val inbounds = rule.textList("inboundTag")
        inbounds.isNotEmpty() && loops.containsAll(inbounds)
    }
}

/** Sends what this rule gives to the outbound [outboundTag] to the balancer [balancerTag] instead. */
internal fun JsonObject.withBalancerFor(outboundTag: String?, balancerTag: String?): JsonObject =
    if (balancerTag == null || stringValue("outboundTag") != outboundTag) this
    else JsonObject(this - "outboundTag" + ("balancerTag" to JsonPrimitive(balancerTag)))

/** This routing with [proxyTag] as the last resort of every balancer that would have let traffic out directly. */
internal fun JsonObject.withoutDirectBalancerFallback(freedomTags: Set<String>, proxyTag: String): JsonObject {
    val balancers = objects("balancers")
    if (balancers.none { it.stringValue("fallbackTag") in freedomTags }) return this
    return updated {
        put("balancers", buildJsonArray {
            balancers.forEach { balancer ->
                val direct = balancer.stringValue("fallbackTag") in freedomTags
                add(if (direct) JsonObject(balancer + ("fallbackTag" to JsonPrimitive(proxyTag))) else balancer)
            }
        })
    }
}

internal fun List<JsonObject>.freedomOutboundTags(): Set<String> =
    filter { outbound -> outbound.stringValue("protocol").equals(XrayProtocols.FREEDOM, ignoreCase = true) }
        .mapNotNull { outbound -> outbound.stringValue("tag") }
        .toSet() + XrayTags.DIRECT

internal fun JsonObject.objects(key: String): List<JsonObject> = arrayValue(key).orEmpty().mapNotNull { it as? JsonObject }

private fun JsonObject.takesEverything(): Boolean =
    keys.all { it in CatchAllRuleKeys } && textList("network").containsAll(listOf("tcp", "udp"))

/** Xray takes a list either as an array or as one comma separated string. */
internal fun JsonObject.textList(key: String): List<String> = when (val value = this[key]) {
    is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    is JsonPrimitive -> value.contentOrNull.orEmpty().split(',')
    else -> emptyList()
}.map(String::trim).filter(String::isNotEmpty)

private val CatchAllRuleKeys = setOf("type", "ruleTag", "network", "outboundTag", "balancerTag")

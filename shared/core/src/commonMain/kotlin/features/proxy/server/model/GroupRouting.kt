// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import engine.vpn.strictFullTunnelRouting
import engine.xray.XrayProtocols
import engine.xray.XrayTags
import engine.xray.objectValue
import engine.xray.objects
import engine.xray.stringValue
import engine.xray.textList
import features.routing.model.DefaultRouteOutboundTag
import features.routing.model.RouteRule
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** The rules a provider wrote in the raw config a group was made from, in SKIPI's own form. */
@Serializable
data class GroupRouting(
    /** As in the app's own routing: 0 AsIs, 1 IPIfNonMatch, 2 IPOnDemand. */
    val domainStrategy: Int,
    val rules: List<RouteRule>,
)

/**
 * The rules this server brings for itself, or null when the app's own apply. The app's own come first, exactly as for a
 * raw server: they apply as soon as one rule is enabled or the default route is not the proxy.
 */
fun ProxyServer<*>.providedRouting(
    appRules: List<RouteRule>,
    appDefaultOutboundTag: String,
    strictFullTunnel: Boolean,
): GroupRouting? {
    val own = (this as? StrategyGroup)?.sourceRouting ?: return null
    val defaultsToProxy = appDefaultOutboundTag.trim().ifBlank { DefaultRouteOutboundTag } == DefaultRouteOutboundTag
    if (!defaultsToProxy || appRules.any(RouteRule::enabled)) return null
    return if (strictFullTunnel) own.copy(rules = strictFullTunnelRouting(DefaultRouteOutboundTag, own.rules).rules) else own
}

/** The routing of a raw config as [GroupRouting], or null when it has no rules for application traffic. */
internal fun JsonObject.toGroupRouting(): GroupRouting? {
    val routing = objectValue("routing") ?: return null
    val protocols = objects("outbounds").associate { it.stringValue("tag") to it.stringValue("protocol")?.lowercase() }
    val rules = routing.objects("rules").mapNotNull { rule -> rule.toRouteRuleOrNull(protocols) }
        .mapIndexed { index, rule -> rule.copy(id = index + 1) }
    if (rules.isEmpty()) return null
    val strategy = when (routing.stringValue("domainStrategy")?.lowercase()) {
        "ipifnonmatch" -> 1
        "ipondemand" -> 2
        else -> 0
    }
    return GroupRouting(strategy, rules)
}

/**
 * Null for a rule the app replaces with its own (DNS, loopbacks, the last one that takes the rest) and for one with a
 * condition SKIPI's rules do not have: without that condition it would take more traffic than its author meant.
 */
private fun JsonObject.toRouteRuleOrNull(outboundProtocols: Map<String?, String?>): RouteRule? {
    if (keys.any { it !in RuleConditions && it !in RuleOtherKeys }) return null
    val outbound = stringValue("outboundTag")
    val target = when (outboundProtocols[outbound]) {
        XrayProtocols.FREEDOM -> XrayTags.DIRECT
        XrayProtocols.BLACKHOLE -> XrayTags.BLOCK
        XrayProtocols.DNS -> return null
        else -> DefaultRouteOutboundTag
    }
    val rule = RouteRule(
        remarks = stringValue("ruleTag").orEmpty(),
        outboundTag = target,
        domain = textList("domain") + textList("domains"),
        ip = textList("ip"),
        process = textList("process"),
        port = textList("port").joinToString(","),
        protocol = textList("protocol").joinToString(","),
        network = textList("network").joinToString(","),
    )
    val onlyNetwork = keys.none { it in RuleConditions && it != "network" }
    return rule.takeUnless { onlyNetwork && textList("network").let { it.isEmpty() || it.containsAll(listOf("tcp", "udp")) } }
}

private val RuleConditions = setOf("domain", "domains", "ip", "process", "port", "protocol", "network")
private val RuleOtherKeys = setOf("type", "ruleTag", "outboundTag", "balancerTag")

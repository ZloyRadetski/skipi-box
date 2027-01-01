// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import engine.xray.arrayValue
import engine.xray.objectValue
import engine.xray.objects
import engine.xray.ownDefaultBalancerTag
import engine.xray.stringValue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** A balancer a provider described in a raw config, in SKIPI's own terms. */
class ProvidedBalancer(
    /** The names of its members, which are servers of the same subscription. */
    val memberNames: List<String>,
    /** The proxy group it makes, still without its members. */
    val group: StrategyGroup,
)

/**
 * The balancer this raw config consists of, when its provider named every member (see [customXrayConfigMemberNames]).
 * Strategy, checks and rules are read from Xray's own fields. Null for any other config and for a strategy SKIPI does not have.
 */
fun Custom.providedBalancer(): ProvidedBalancer? {
    // Most servers of a subscription are no balancers: they are not worth parsing.
    if ("\"$CustomSkipiKey\"" !in configJson) return null
    val names = customXrayConfigMemberNames(configJson).ifEmpty { return null }
    val config = runCatching { parseCustomXrayConfigJsonObject(configJson) }.getOrNull() ?: return null
    val tag = config.ownDefaultBalancerTag() ?: return null
    val balancer = config.objectValue("routing")?.objects("balancers")?.first { it.stringValue("tag") == tag } ?: return null

    val selectors = balancer.arrayValue("selector").orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    val memberTags = config.objects("outbounds").mapNotNull { it.stringValue("tag") }
        .filter { outbound -> selectors.any(outbound::startsWith) }
    val memberNames = memberTags.map { names[it] ?: return null }.ifEmpty { return null }

    val strategy = balancer.objectValue("strategy")
    val type = ProvidedStrategies.firstOrNull { it.equals(strategy?.stringValue("type"), ignoreCase = true) } ?: return null
    val ping = config.objectValue("burstObservatory")?.objectValue("pingConfig")
    val defaults = StrategyGroup()
    return ProvidedBalancer(
        memberNames = memberNames,
        group = StrategyGroup(
            remarks = remarks,
            strategy = type,
            sourceBalancerTag = tag,
            sourceRouting = config.toGroupRouting(),
            probeUrl = ping?.stringValue("destination").orEmpty(),
            probeInterval = ping?.stringValue("interval") ?: defaults.probeInterval,
            probeTimeout = ping?.stringValue("timeout") ?: defaults.probeTimeout,
            leastLoad = strategy?.objectValue("settings")
                ?.takeIf { type == StrategyGroupConstants.TYPE_LEAST_LOAD }
                ?.toLeastLoadSettings(sampling = ping?.number("sampling")?.intOrNull),
        ),
    )
}

private fun JsonObject.toLeastLoadSettings(sampling: Int?): LeastLoadSettings {
    val defaults = LeastLoadSettings()
    return LeastLoadSettings(
        expected = number("expected")?.intOrNull ?: defaults.expected,
        baselines = arrayValue("baselines").orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
        maxRtt = stringValue("maxRTT").orEmpty(),
        tolerance = number("tolerance")?.doubleOrNull,
        sampling = sampling ?: defaults.sampling,
    )
}

private fun JsonObject.number(key: String): JsonPrimitive? = this[key] as? JsonPrimitive

private val ProvidedStrategies = listOf(
    StrategyGroupConstants.TYPE_LEAST_PING,
    StrategyGroupConstants.TYPE_LEAST_LOAD,
    StrategyGroupConstants.TYPE_RANDOM,
    StrategyGroupConstants.TYPE_ROUND_ROBIN,
)

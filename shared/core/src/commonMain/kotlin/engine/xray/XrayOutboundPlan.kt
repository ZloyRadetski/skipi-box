// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import engine.network.NetworkDefaults
import features.proxy.server.model.LeastLoadSettings
import features.proxy.server.model.ProxyServer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A generated or raw outbound that can be rendered by either SKIPI runtime. */
data class XrayProxyOutboundServer(
    val tag: String,
    val server: ProxyServer<*>? = null,
    /** A primary outbound extracted from a simple raw Xray/JSON server. */
    val customOutbound: JsonObject? = null,
    val dialerProxyTag: String? = null,
    val allowFragment: Boolean = true,
)

enum class XrayRouteTargetKind {
    Outbound,
    Balancer,
}

/** A routing destination, represented in Xray as an outbound or a balancer tag. */
data class XrayRouteTarget(
    val tag: String,
    val kind: XrayRouteTargetKind,
) {
    fun applyTo(builder: JsonObjectBuilder) {
        when (kind) {
            XrayRouteTargetKind.Outbound -> builder.put("outboundTag", tag)
            XrayRouteTargetKind.Balancer -> builder.put("balancerTag", tag)
        }
    }
}

data class XrayBalancerPlan(
    val tag: String,
    val selector: String,
    val strategy: String,
    /**
     * A real member used while observatory data is not available or all
     * members are temporarily unhealthy. It must never resolve to a generated
     * loopback default outbound, or a balancer can route to itself.
     */
    val fallbackTag: String? = null,
    val leastLoad: LeastLoadSettings? = null,
)

/** Portable output of proxy, balancer, and route planning. */
data class XrayOutboundPlan(
    val proxyOutbounds: List<XrayProxyOutboundServer>,
    val balancers: List<XrayBalancerPlan>,
    val observatorySelectors: List<String>,
    val routeTargets: Map<String, XrayRouteTarget>,
    val dnsHostServers: List<String>,
    val observatoryProbeUrl: String? = null,
    val observatoryProbeInterval: String? = null,
    val observatoryProbeTimeout: String? = null,
    /** How many checks a member is judged by; set when a balancer needs the burst observatory instead of the plain one. */
    val burstSampling: Int? = null,
    /** Balancer members left out because they cannot run; the host says so in its log. */
    val skippedMemberIds: Set<Int> = emptySet(),
)

/** Shared JSON renderer for Xray's routing balancer entries. */
fun buildXrayBalancers(plans: List<XrayBalancerPlan>): List<JsonObject> = plans.map { plan ->
    buildJsonObject {
        put("tag", plan.tag)
        put("selector", buildJsonArray { add(plan.selector) })
        put(
            "strategy",
            buildJsonObject {
                put("type", plan.strategy)
                plan.leastLoad?.let { put("settings", it.toXraySettings()) }
            },
        )
        plan.fallbackTag?.let { fallbackTag ->
            put("fallbackTag", fallbackTag)
        }
    }
}

private fun LeastLoadSettings.toXraySettings(): JsonObject = buildJsonObject {
    put("expected", expected)
    if (baselines.isNotEmpty()) put("baselines", buildJsonArray { baselines.forEach(::add) })
    maxRtt.takeIf(String::isNotBlank)?.let { put("maxRTT", it) }
    tolerance?.let { put("tolerance", it) }
}

/**
 * The prober of this plan's balancers, as the config key it goes under and its block, or null without balancers.
 * Xray runs one prober for all of them: the burst one when a least load balancer needs the spread of several checks.
 */
fun XrayOutboundPlan.observatoryEntry(): Pair<String, JsonObject>? {
    val sampling = burstSampling
        ?: return buildXrayObservatory(
            selectors = observatorySelectors,
            probeUrl = observatoryProbeUrl,
            probeInterval = observatoryProbeInterval,
            probeTimeout = observatoryProbeTimeout,
        )?.let { "observatory" to it }
    return "burstObservatory" to buildJsonObject {
        put("subjectSelector", buildJsonArray { observatorySelectors.distinct().forEach(::add) })
        put(
            "pingConfig",
            buildJsonObject {
                put("destination", observatoryProbeUrl?.takeIf(String::isNotBlank) ?: NetworkDefaults.CONNECTIVITY_CHECK_URL)
                put("interval", observatoryProbeInterval?.takeIf(String::isNotBlank) ?: "1m")
                put("timeout", observatoryProbeTimeout?.takeIf(String::isNotBlank) ?: "5s")
                put("sampling", sampling)
            },
        )
    }
}

/** Shared JSON renderer for an Xray observatory block. */
fun buildXrayObservatory(
    selectors: List<String>,
    probeUrl: String? = null,
    probeInterval: String? = null,
    @Suppress("UNUSED_PARAMETER") probeTimeout: String? = null,
    fallbackProbeUrl: String = NetworkDefaults.CONNECTIVITY_CHECK_URL,
    fallbackProbeInterval: String = "1m",
): JsonObject? {
    if (selectors.isEmpty()) return null
    return buildJsonObject {
        put("subjectSelector", buildJsonArray { selectors.distinct().forEach(::add) })
        put("probeURL", probeUrl?.takeIf(String::isNotBlank) ?: fallbackProbeUrl)
        put("probeInterval", probeInterval?.takeIf(String::isNotBlank) ?: fallbackProbeInterval)
        put("enableConcurrency", true)
    }
}

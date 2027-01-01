// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.proxy

import app.ProxyServerLatencyTesting
import engine.xray.XrayBalancerPlan
import engine.xray.XrayOutboundPlan
import engine.xray.XrayProxyOutboundServer
import engine.xray.XrayRouteTarget
import engine.xray.XrayRouteTargetKind
import engine.xray.XrayTags
import features.config.ShadowrocketPolicyGroup
import features.config.ShadowrocketPolicyGroupTagPrefix
import features.proxy.server.list.isLatencyFailureText
import features.proxy.server.model.AmneziaWg
import features.proxy.server.model.ChainProxy
import features.proxy.server.model.Custom
import features.proxy.server.model.LeastLoadSettings
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.StrategyGroupConstants
import features.proxy.server.model.customXrayConfigPrimaryProxyOutbound
import features.proxy.server.model.customXrayConfigProxyServerHosts
import features.proxy.server.model.isCompositeProxyServer
import features.proxy.server.model.isCustomProxyServer
import features.proxy.server.model.NaiveProxy
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.serverHost
import features.proxy.server.model.toXrayBalancerStrategy
import features.routing.model.RouteRule

/** Explicit platform inputs for planning Xray outbounds from the live server list. */
data class XrayOutboundPlanningInput(
    val selectedServer: ProxyServerRow,
    val servers: List<ProxyServerRow>,
    val routeRules: List<RouteRule>,
    val defaultRouteOutboundTag: String,
    val shadowrocketPolicyGroups: List<ShadowrocketPolicyGroup>,
    val trafficConfigContentById: Map<Int, String>,
    val enableLocalDns: Boolean,
    val enableFragment: Boolean,
    val subscriptionPingUrl: String,
    val stripLeadingFlag: (String) -> String,
    /**
     * Set when [selectedServer] is a raw JSON that keeps its own proxy outbound under this tag. The planner then
     * adds no outbound for it: `proxy`, and the raw server named by its id, route to that tag, and only the other
     * servers and groups the rules name become outbounds and balancers.
     */
    val rawProxyTag: String? = null,
    /** Whether the host can run this server as a balancer member; one it cannot is left out of the balancer. */
    val isUsableMember: (ProxyServer<*>) -> Boolean = { true },
)

/** Portable counterpart of Android's live-list Xray outbound planner. */
object XrayOutboundPlanner {
    fun plan(input: XrayOutboundPlanningInput): XrayOutboundPlan = Planning(input).build()

    private class Planning(
        private val input: XrayOutboundPlanningInput,
    ) {
        private val proxyOutbounds = mutableListOf<XrayProxyOutboundServer>()
        private val balancers = mutableListOf<XrayBalancerPlan>()
        private val observatorySelectors = mutableListOf<String>()
        private val routeTargets = linkedMapOf<String, XrayRouteTarget>()
        private val addedOutboundTags = mutableSetOf<String>()
        private val balancerTagsByShape = mutableMapOf<BalancerShape, String>()
        private val dnsHostServers = mutableListOf<String>()
        private val skippedMemberIds = linkedSetOf<Int>()

        /** The one AmneziaWG tunnel this route runs: Core has a single runner. Servers named directly come first. */
        private var amneziaWgTunnel: AmneziaWg? = null
        private var observatoryProbeUrl: String? = null
        private var observatoryProbeInterval: String? = null
        private var observatoryProbeTimeout: String? = null
        private var burstSampling: Int? = null

        fun build(): XrayOutboundPlan {
            val rawProxyTag = input.rawProxyTag
            amneziaWgTunnel = (listOf(input.selectedServer) + routeTargetServers())
                .firstNotNullOfOrNull { it.server as? AmneziaWg }
            if (rawProxyTag == null) {
                addRouteTarget(XrayTags.PROXY, input.selectedServer)
            } else {
                val rawTarget = XrayRouteTarget(rawProxyTag, XrayRouteTargetKind.Outbound)
                routeTargets[XrayTags.PROXY] = rawTarget
                routeTargets[input.selectedServer.id.toString()] = rawTarget
            }
            routeTargetServers().forEach { server ->
                val id = server.id.toString()
                // A rule naming the selected server means what `proxy` already is: a second copy would
                // probe every member twice and open a second tunnel with the same keys.
                if (server.id == input.selectedServer.id) {
                    routeTargets[id] = routeTargets.getValue(XrayTags.PROXY)
                } else {
                    addRouteTarget(id, server)
                }
            }
            addShadowrocketPolicyGroupTargets()
            addFixedRouteTargets()
            return XrayOutboundPlan(
                proxyOutbounds = proxyOutbounds,
                balancers = balancers,
                observatorySelectors = observatorySelectors.distinct(),
                routeTargets = routeTargets,
                dnsHostServers = dnsHostServers.distinct(),
                observatoryProbeUrl = observatoryProbeUrl,
                observatoryProbeInterval = observatoryProbeInterval
                    ?: DefaultBalancerProbeInterval.takeIf { balancers.isNotEmpty() },
                observatoryProbeTimeout = observatoryProbeTimeout,
                burstSampling = burstSampling,
                skippedMemberIds = skippedMemberIds,
            )
        }

        private fun addFixedRouteTargets() {
            routeTargets[XrayTags.DIRECT] = XrayRouteTarget(XrayTags.DIRECT, XrayRouteTargetKind.Outbound)
            routeTargets[XrayTags.BLOCK] = XrayRouteTarget(XrayTags.BLOCK, XrayRouteTargetKind.Outbound)
            if (input.enableLocalDns) {
                routeTargets[XrayTags.DNS_OUT] = XrayRouteTarget(XrayTags.DNS_OUT, XrayRouteTargetKind.Outbound)
            }
            if (input.enableFragment) {
                routeTargets[XrayTags.FRAGMENT] = XrayRouteTarget(XrayTags.FRAGMENT, XrayRouteTargetKind.Outbound)
            }
        }

        private fun routeTargetServers(): List<ProxyServerRow> {
            val routeOutboundTags = (input.routeRules
                .filter(RouteRule::enabled)
                .map { rule -> rule.outboundTag } + input.defaultRouteOutboundTag)
                .map { tag -> tag.trim() }
                .filter { tag -> tag.isNotEmpty() && tag !in XrayTags.FIXED_OUTBOUND_TAGS }
                .toSet()
            return input.servers.filter { server ->
                server.id.toString() in routeOutboundTags &&
                    (input.rawProxyTag == null || server.id != input.selectedServer.id)
            }
        }

        /**
         * Shadowrocket profile groups are aliases over existing subscription/manual
         * servers. They never create a second hidden copy of an endpoint.
         */
        private fun addShadowrocketPolicyGroupTargets() {
            val usedTags = (input.routeRules.map { rule -> rule.outboundTag } + input.defaultRouteOutboundTag)
                .map(String::trim)
                .filter { tag -> tag.startsWith(ShadowrocketPolicyGroupTagPrefix) }
                .toSet()
            val enabledTags = (input.routeRules.filter(RouteRule::enabled).map { rule -> rule.outboundTag } +
                input.defaultRouteOutboundTag).map(String::trim).toSet()
            usedTags.forEach { tag ->
                val group = input.shadowrocketPolicyGroups.firstOrNull { it.outboundTag == tag } ?: return@forEach
                addShadowrocketPolicyGroup(tag, group, required = tag in enabledTags)
            }
        }

        private fun addShadowrocketPolicyGroup(
            tag: String,
            group: ShadowrocketPolicyGroup,
            /** A group only a disabled rule names is skipped when empty; one in use must not vanish silently. */
            required: Boolean = true,
        ) {
            val matchingStrategy = input.servers.mapNotNull { it.server as? StrategyGroup }
                .firstOrNull { it.sourcePolicyGroupName.equals(group.name, ignoreCase = true) }
            val members = if (matchingStrategy != null) {
                strategyGroupMembers(matchingStrategy)
            } else {
                shadowrocketPolicyGroupMembers(group)
            }
            if (members.isEmpty()) {
                if (!required) return
                error("Proxy group '${group.name}' has no usable servers")
            }
            when (group.type.lowercase()) {
                "select" -> {
                    val targetMember = members.firstOrNull { it.id == matchingStrategy?.selectedMemberId } ?: members.first()
                    addNormalOutbound(tag = tag, server = targetMember)
                }

                "url-test", "fallback", "leastping", "load-balance", "random", "round-robin", "roundrobin", "least-load", "leastload" -> {
                    addBalancer(
                        tag = tag,
                        groupName = group.name,
                        strategy = group.type.toXrayBalancerStrategy(),
                        members = members,
                        selectedMemberId = matchingStrategy?.selectedMemberId,
                        keepsOrder = group.type.equals("fallback", ignoreCase = true),
                        leastLoad = matchingStrategy?.leastLoad,
                        probe = BalancerProbe(
                            url = matchingStrategy?.probeUrl?.trim()?.takeIf(String::isNotEmpty)
                                ?: group.url.trim().takeIf(String::isNotEmpty)
                                ?: input.subscriptionPingUrl.trim().takeIf(String::isNotEmpty),
                            interval = matchingStrategy?.probeInterval?.trim()?.takeIf(String::isNotEmpty)
                                ?: group.intervalSeconds?.let { "${it}s" },
                            timeout = matchingStrategy?.probeTimeout?.trim()?.takeIf(String::isNotEmpty)
                                ?: group.timeoutSeconds?.let { "${it}s" },
                        ),
                    )
                }

                else -> addNormalOutbound(tag = tag, server = members.first())
            }
        }

        private fun addRouteTarget(tag: String, server: ProxyServerRow) {
            when (val proxyServer = server.server) {
                is StrategyGroup -> addStrategyGroup(tag, proxyServer)
                is ChainProxy -> addChainProxy(tag, proxyServer)
                is Custom -> addCustomOutbound(tag, proxyServer)
                else -> addNormalOutbound(tag, server)
            }
        }

        private fun addCustomOutbound(
            tag: String,
            custom: Custom,
        ) {
            if (tag in addedOutboundTags) return
            val primaryOutbound = customXrayConfigPrimaryProxyOutbound(custom.configJson)
                ?: error("Custom server '${custom.remarks}' has no usable proxy outbound")
            proxyOutbounds += XrayProxyOutboundServer(
                tag = tag,
                customOutbound = primaryOutbound,
            )
            if (custom.overrideInboundAndDns) {
                dnsHostServers += customXrayConfigProxyServerHosts(custom.configJson)
            }
            routeTargets[tag] = XrayRouteTarget(tag, XrayRouteTargetKind.Outbound)
            addedOutboundTags += tag
        }

        private fun addNormalOutbound(
            tag: String,
            server: ProxyServerRow,
            dialerProxyTag: String? = null,
            allowFragment: Boolean = true,
        ) {
            if (tag in addedOutboundTags) return
            (server.server as? Custom)?.let { custom ->
                addCustomOutbound(tag, custom)
                return
            }
            proxyOutbounds += XrayProxyOutboundServer(
                tag = tag,
                server = server.server,
                dialerProxyTag = dialerProxyTag,
                // NaiveProxy brings its own padding and is TCP only: fragment does not apply.
                allowFragment = allowFragment && server.server !is NaiveProxy,
            )
            dnsHostServers += server.server.serverHost()
            routeTargets[tag] = XrayRouteTarget(tag, XrayRouteTargetKind.Outbound)
            addedOutboundTags += tag
        }

        private fun addStrategyGroup(tag: String, strategyGroup: StrategyGroup) {
            val members = strategyGroupMembers(strategyGroup)
            if (members.isEmpty()) {
                error("Strategy group '${strategyGroup.remarks}' has no available proxy servers")
            }
            if (strategyGroup.strategy == StrategyGroupConstants.TYPE_SELECT) {
                val targetMember = members.firstOrNull { it.id == strategyGroup.selectedMemberId } ?: members.first()
                addNormalOutbound(
                    tag = tag,
                    server = targetMember,
                )
                routeTargets[tag] = XrayRouteTarget(tag, XrayRouteTargetKind.Outbound)
                return
            }
            addBalancer(
                tag = tag,
                groupName = strategyGroup.remarks,
                strategy = strategyGroup.strategy.toXrayBalancerStrategy(),
                members = members,
                selectedMemberId = strategyGroup.selectedMemberId,
                // A verified startup member is carried in selectedMemberId only for this generated
                // config; for an ordered fallback it must also be Xray's real fallbackTag.
                keepsOrder = strategyGroup.strategy == StrategyGroupConstants.TYPE_FALLBACK,
                leastLoad = strategyGroup.leastLoad,
                probe = BalancerProbe(
                    url = strategyGroup.probeUrl.trim().takeIf(String::isNotEmpty)
                        ?: input.subscriptionPingUrl.trim().takeIf(String::isNotEmpty),
                    interval = strategyGroup.probeInterval.trim().takeIf(String::isNotEmpty),
                    timeout = strategyGroup.probeTimeout.trim().takeIf(String::isNotEmpty),
                ),
            )
        }

        /**
         * One balancer over [members]. A latency-driven strategy probes its members every round, so only the
         * best [BalancerProbeMemberLimit] join it: probing a whole subscription at once saturates the link,
         * times the probes out and marks healthy servers dead. A leastPing balancer only consumes the regular
         * Observatory, which probes members concurrently and lets fallbackTag carry traffic until its first result.
         * A [tag] that would build the same balancer as an earlier one routes to that one instead.
         * A member that cannot run is left out: Xray refuses the whole configuration for one bad outbound.
         */
        private fun addBalancer(
            tag: String,
            groupName: String,
            strategy: String,
            members: List<ProxyServerRow>,
            selectedMemberId: Int?,
            keepsOrder: Boolean,
            leastLoad: LeastLoadSettings?,
            probe: BalancerProbe,
        ) {
            val spread = leastLoad.takeIf { strategy == StrategyGroupConstants.TYPE_LEAST_LOAD }
            val usable = usableMembers(members, selectedMemberId)
            check(usable.isNotEmpty()) { "Balancer '$groupName' has no servers that can be started" }
            val selected = usable.firstOrNull { it.id == selectedMemberId }
            // An ordered fallback falls back to the head of its list, so the head must join a capped balancer.
            val orderedHead = usable.first().takeIf { keepsOrder }
            // Whoever set the spread up chose the members with it: none is dropped for a delay measured once.
            val joined = if (strategy.isLatencyDriven() && spread == null) {
                usable.fastestFirst(listOfNotNull(selected, orderedHead).distinct(), BalancerProbeMemberLimit)
            } else {
                usable
            }
            val fallbackMember = selected ?: orderedHead ?: joined.minBy { it.latency.latencyRank() }

            observatoryProbeUrl = observatoryProbeUrl ?: probe.url
            observatoryProbeInterval = shorterProbeInterval(observatoryProbeInterval, probe.interval)
            observatoryProbeTimeout = observatoryProbeTimeout ?: probe.timeout
            spread?.let { burstSampling = maxOf(burstSampling ?: 1, it.sampling) }

            val shape = BalancerShape(strategy, joined.map { it.id }, fallbackMember.id, spread)
            balancerTagsByShape[shape]?.let { existingTag ->
                routeTargets[tag] = XrayRouteTarget(existingTag, XrayRouteTargetKind.Balancer)
                return
            }
            balancerTagsByShape[shape] = tag

            val selector = "$tag-policy-"
            joined.forEach { member -> addNormalOutbound(tag = "$selector${member.id}", server = member) }
            observatorySelectors += selector
            balancers += XrayBalancerPlan(
                tag = tag,
                selector = selector,
                strategy = strategy,
                fallbackTag = "$selector${fallbackMember.id}",
                leastLoad = spread,
            )
            routeTargets[tag] = XrayRouteTarget(tag, XrayRouteTargetKind.Balancer)
        }

        private fun usableMembers(members: List<ProxyServerRow>, selectedMemberId: Int?): List<ProxyServerRow> {
            val runnable = members.filter { member -> member.server.canBecomeOutbound() && input.isUsableMember(member.server) }
            // Of several different AmneziaWG tunnels one can run: the member in use, else the fastest known.
            val tunnel = amneziaWgTunnel ?: runnable.filter { it.server is AmneziaWg }
                .let { rows -> rows.firstOrNull { it.id == selectedMemberId } ?: rows.minByOrNull { it.latency.latencyRank() } }
                ?.let { it.server as AmneziaWg }
                ?.also { amneziaWgTunnel = it }
            val usable = runnable.filter { member ->
                val awg = member.server as? AmneziaWg ?: return@filter true
                tunnel != null && awg.matchesRuntimeConfig(tunnel)
            }
            val usableIds = usable.mapTo(hashSetOf()) { it.id }
            members.mapNotNullTo(skippedMemberIds) { member -> member.id.takeIf { it !in usableIds } }
            return usable
        }

        private fun ProxyServer<*>.canBecomeOutbound(): Boolean = when (this) {
            is Custom -> customXrayConfigPrimaryProxyOutbound(configJson) != null
            // Core's runner refuses these before Xray even starts.
            is AmneziaWg -> finalMask.isBlank() && validateFull().isEmpty()
            else -> runCatching { toXrayOutbound(XrayTags.PROXY).toJsonObject() }.isSuccess
        }

        private fun addChainProxy(tag: String, chainProxy: ChainProxy) {
            val members = chainProxyMembers(chainProxy)
            if (members.size < 2) {
                error("Proxy chain '${chainProxy.remarks}' requires at least two available proxy servers")
            }
            if (chainProxy.proxyServerIds.any { it !in serversById }) {
                error("Proxy chain '${chainProxy.remarks}' has a proxy server that no longer exists")
            }
            val chainOutbounds = members.reversed()
            chainOutbounds.forEachIndexed { index, member ->
                addNormalOutbound(
                    tag = chainProxyOutboundTag(tag, index),
                    server = member,
                    dialerProxyTag = if (index < chainOutbounds.lastIndex) chainProxyOutboundTag(tag, index + 1) else null,
                    allowFragment = false,
                )
            }
            routeTargets[tag] = XrayRouteTarget(tag, XrayRouteTargetKind.Outbound)
        }

        // First row wins for a repeated id, as a linear scan would.
        private val serversById: Map<Int, ProxyServerRow> by lazy {
            HashMap<Int, ProxyServerRow>(input.servers.size * 2).also { index ->
                input.servers.forEach { server -> index.putIfAbsent(server.id, server) }
            }
        }

        private fun chainProxyMembers(chainProxy: ChainProxy): List<ProxyServerRow> {
            return chainProxy.proxyServerIds.mapNotNull { memberId ->
                serversById[memberId]?.takeIf { server -> !server.server.isCompositeProxyServer() }
                    ?.takeUnless { server -> server.server.isCustomProxyServer() }
            }
        }

        private fun strategyGroupMembers(strategyGroup: StrategyGroup): List<ProxyServerRow> =
            resolveStrategyGroupMembers(
                strategyGroup = strategyGroup,
                servers = input.servers,
                trafficConfigContentById = input.trafficConfigContentById,
                stripLeadingFlag = input.stripLeadingFlag,
            ).mapNotNull { resolved -> serversById[resolved.id] }

        private fun shadowrocketPolicyGroupMembers(group: ShadowrocketPolicyGroup): List<ProxyServerRow> =
            resolveShadowrocketPolicyGroupMembers(
                group = group,
                policyGroups = input.shadowrocketPolicyGroups,
                servers = input.servers,
                trafficConfigContentById = input.trafficConfigContentById,
                stripLeadingFlag = input.stripLeadingFlag,
            ).mapNotNull { resolved -> serversById[resolved.id] }
    }
}

/** How many members a latency-driven balancer probes; the rest of a large subscription stays out of it. */
internal const val BalancerProbeMemberLimit = 16

/**
 * A dead member stays out of rotation until the next probe round, so a long default leaves every new
 * connection waiting on it. Used when no group asks for its own interval.
 */
private const val DefaultBalancerProbeInterval = StrategyGroupConstants.DEFAULT_PROBE_INTERVAL

/** What makes two balancers interchangeable. */
private data class BalancerShape(
    val strategy: String,
    val memberIds: List<Int>,
    val fallbackMemberId: Int,
    val leastLoad: LeastLoadSettings?,
)

private class BalancerProbe(val url: String?, val interval: String?, val timeout: String?)

private fun String.isLatencyDriven(): Boolean =
    this == StrategyGroupConstants.TYPE_LEAST_PING || this == StrategyGroupConstants.TYPE_LEAST_LOAD

/**
 * At most [limit] members, the fastest known first. [pinned] members always stay; members never
 * measured keep their order behind the measured ones, and failed ones come last.
 */
private fun List<ProxyServerRow>.fastestFirst(pinned: List<ProxyServerRow>, limit: Int): List<ProxyServerRow> {
    if (size <= limit) return this
    val ranked = sortedBy { it.latency.latencyRank() }.filter { member -> pinned.none { it === member } }
    return (pinned + ranked).take(limit)
}

/**
 * One observatory serves every balancer, so it probes at the shortest interval any group asks for.
 * A value that cannot be read ("soon") never replaces a valid one.
 */
private fun shorterProbeInterval(current: String?, candidate: String?): String? {
    val candidateSeconds = candidate?.probeIntervalSeconds() ?: return current
    val currentSeconds = current?.probeIntervalSeconds() ?: return candidate
    return if (candidateSeconds < currentSeconds) candidate else current
}

private fun String.probeIntervalSeconds(): Long? {
    val text = trim().lowercase()
    val unit = text.lastOrNull() ?: return null
    val amount = text.dropLast(1).toLongOrNull()?.takeIf { it > 0 } ?: return null
    return when (unit) {
        's' -> amount
        'm' -> amount * 60
        'h' -> amount * 3600
        else -> null
    }
}

private fun chainProxyOutboundTag(tag: String, index: Int): String =
    if (index == 0) tag else "$tag-chain-$index"

/**
 * Lower is better: a measured latency, then never measured (or being measured), then failed. Any other text
 * without a number is a failure, since the host's failure message is localized.
 */
private fun String.latencyRank(): Long {
    val trimmed = trim()
    if (trimmed.isEmpty() || trimmed == ProxyServerLatencyTesting) return UnknownLatencyRank
    if (isLatencyFailureText(trimmed)) return FailedLatencyRank
    return latencyRegex.find(trimmed)?.value?.toLongOrNull() ?: FailedLatencyRank
}

private const val UnknownLatencyRank = Long.MAX_VALUE - 1
private const val FailedLatencyRank = Long.MAX_VALUE

private val latencyRegex = Regex("""\d+""")

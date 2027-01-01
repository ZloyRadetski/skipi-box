// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app

import engine.stats.ProxyTrafficStatsRuntime
import engine.xray.XrayTags
import features.config.ShadowrocketPolicyGroupTagPrefix
import features.proxy.server.model.Custom
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.customXrayConfigMemberNames

/**
 * Resolves the target frozen into a running tunnel. For a balancer, the
 * latest outbound carrying traffic identifies the member currently in use.
 */
internal fun AppState.activeTunnelTargetDisplayName(
    runtime: ProxyTrafficStatsRuntime?,
    activeOutboundTag: String?,
    directName: String,
    blockName: String,
    unavailableName: String = "\u2014",
): String {
    val effectiveState = withActiveTrafficConfigApplied()
    val finalTag = runtime?.finalOutboundTag
        ?.trim()
        ?.takeIf(String::isNotBlank)
        ?: effectiveState.defaultRouteOutboundTag.trim().ifBlank { DefaultRouteOutboundTag }
    val selectedServer = proxyServers.firstOrNull { server ->
        server.id == (runtime?.selectedServerId ?: selectedProxyServerId)
    }
    val observedServer = activeOutboundTag
        ?.proxyServerIdFromOutboundTag()
        ?.let { id -> proxyServers.firstOrNull { server -> server.id == id } }
    // The fast startup probe has already chosen a member, but Xray does not
    // publish outbound traffic counters until its first sampling cycle.
    val startupMember = runtime?.startupStrategyMemberId
        ?.let { id -> proxyServers.firstOrNull { server -> server.id == id } }
    val displayedMember = observedServer ?: startupMember

    return when (finalTag) {
        XrayTags.DIRECT -> directName
        XrayTags.BLOCK -> blockName
        else -> {
            val targetServer = if (finalTag == XrayTags.PROXY) {
                selectedServer
            } else {
                proxyServers.firstOrNull { server -> server.proxyServerOutboundTag() == finalTag }
            }
            val policyGroupName = effectiveState.shadowrocketPolicyGroups
                .firstOrNull { group -> group.outboundTag == finalTag }
                ?.name
            when {
                policyGroupName != null -> policyGroupName.withObservedMember(displayedMember)
                targetServer?.server is StrategyGroup -> targetServer.displayName().withObservedMember(displayedMember)
                targetServer != null -> targetServer.displayName().withObservedMember(targetServer.ownMemberName(activeOutboundTag))
                finalTag.startsWith(ShadowrocketPolicyGroupTagPrefix) -> {
                    finalTag.removePrefix(ShadowrocketPolicyGroupTagPrefix).withObservedMember(displayedMember)
                }

                selectedServer != null -> selectedServer.displayName()
                else -> unavailableName
            }
        }
    }
}

/**
 * Remembers the Home title of the running tunnel. Resolving it applies the active profile to every server, and
 * every ping result changes the state, so it is resolved again only when something it reads has changed.
 */
internal class ActiveTunnelTitleCache {
    private var key: Key? = null
    private var title = ""

    fun title(
        state: AppState,
        runtime: ProxyTrafficStatsRuntime?,
        activeOutboundTag: String?,
        directName: String,
        blockName: String,
    ): String {
        // Everything activeTunnelTargetDisplayName reads, the profile's runtime plan included.
        val next = Key(
            servers = state.proxyServers,
            settings = listOf(
                state.selectedProxyServerId,
                state.defaultRouteOutboundTag,
                state.activeTrafficConfigId,
                state.trafficConfigs,
                state.enableIpv6,
                state.enableIpv6Prefer,
                state.proxyDns,
                state.directDns,
                state.directDnsDomains,
                state.dnsHosts,
                runtime,
                activeOutboundTag,
                directName,
                blockName,
            ),
        )
        val previous = key
        if (previous == null || previous.settings != next.settings || !previous.servers.sameIgnoringLatency(next.servers)) {
            title = state.activeTunnelTargetDisplayName(runtime, activeOutboundTag, directName, blockName)
        }
        key = next
        return title
    }

    private class Key(val servers: List<ProxyServerState>, val settings: List<Any?>)
}

/** Whether two server lists differ at most in the ping results. */
internal fun List<ProxyServerState>.sameIgnoringLatency(other: List<ProxyServerState>): Boolean {
    if (this === other) return true
    if (size != other.size) return false
    return indices.all { index ->
        val mine = this[index]
        val theirs = other[index]
        mine === theirs ||
            mine.id == theirs.id && mine.groupId == theirs.groupId &&
            (mine.server === theirs.server || mine.server == theirs.server)
    }
}

private fun String.withObservedMember(member: ProxyServerState?): String = withObservedMember(member?.displayName())

private fun String.withObservedMember(memberName: String?): String =
    if (memberName.isNullOrBlank()) this else "$this \u2014 $memberName"

/** The server inside a raw balancer that carries the traffic, when its provider named it. */
private fun ProxyServerState.ownMemberName(outboundTag: String?): String? =
    (server as? Custom)?.takeIf { outboundTag != null }?.let { customXrayConfigMemberNames(it.configJson)[outboundTag] }

private fun ProxyServerState.displayName(): String {
    val info = server.getInfo()
    return info.remarks.ifBlank { info.protocol.ifBlank { "#$id" } }
}

internal fun String.proxyServerIdFromOutboundTag(): Int? {
    return toIntOrNull()
        ?: substringAfterLast("-policy-", missingDelimiterValue = "").toIntOrNull()
}

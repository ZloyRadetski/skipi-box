// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.config

import app.skipi.app.proxy.DefaultAutoBalancerGroupId
import app.skipi.app.proxy.ProxyServerRow
import features.config.TrafficConfigState
import features.config.analyzeShadowrocketConfig
import features.proxy.server.model.ProxyServerInfo
import features.proxy.server.model.StrategyGroup

fun projectTrafficConfigSourcedProxyGroups(
    trafficConfigs: List<TrafficConfigState>,
): List<TrafficConfigProxyGroupItem> = trafficConfigs.flatMap { config ->
    config.rawConfig.analyzeShadowrocketConfig().proxyGroups.map { group ->
        TrafficConfigProxyGroupItem(
            key = "source:${config.id}:${group.lineNumber}",
            name = group.name,
            subtitle = config.name,
            badge = group.type,
        )
    }
}

fun projectTrafficConfigGlobalProxyGroups(
    proxyServers: List<ProxyServerRow>,
): List<TrafficConfigProxyGroupItem> = proxyServers.filter { state ->
    state.groupId == DefaultAutoBalancerGroupId &&
        (state.server as? StrategyGroup)?.sourceTrafficConfigId == null
}.map { state -> globalProxyGroupItem(state.id, state.server.getInfo()) }

/** One global row; a blank name or address of [info] falls back as on Android. */
fun globalProxyGroupItem(serverId: Int, info: ProxyServerInfo): TrafficConfigProxyGroupItem =
    TrafficConfigProxyGroupItem(
        key = "global:$serverId",
        name = info.remarks.ifBlank { info.protocol },
        subtitle = info.address.ifBlank { "Auto-Balancer" },
        badge = "StrategyGroup",
    )

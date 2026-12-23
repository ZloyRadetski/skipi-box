// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import app.AppState
import features.proxy.server.model.isRemovedPersistedProxyServer

internal data class PersistedAppState(
    val subscriptionGroups: List<SubscriptionGroupEntity>,
    val proxyServers: List<ProxyServerEntity>,
    val routingRules: List<RouteRuleEntity>,
    val proxyAppListSelectedApps: List<ProxyAppListSelectedAppEntity>,
) {
    // Decoding a large library is slow, and start-up asks for the state more than once.
    private val restoredSubscriptionGroups by lazy { subscriptionGroups.map { group -> group.toState() } }
    private val restoredProxyServerList by lazy { proxyServers.mapNotNull { server -> server.toState() } }
    private val restoredRouteRules by lazy { routingRules.map { rule -> rule.toState() } }

    fun hasRoomContent(): Boolean {
        return subscriptionGroups.isNotEmpty() ||
            proxyServers.isNotEmpty() ||
            routingRules.isNotEmpty() ||
            proxyAppListSelectedApps.isNotEmpty()
    }

    fun toAppState(settings: AppState): AppState {
        // Rows this version cannot read stay in the database, so their ids are taken.
        val highestStoredServerId = proxyServers
            .filterNot { server -> server.serverJson.isRemovedPersistedProxyServer() }
            .maxOfOrNull { it.id } ?: 0
        val restoredSelectedProxyServerId = settings.selectedProxyServerId
            .takeIf { serverId -> restoredProxyServerList.any { server -> server.id == serverId } }
            ?: restoredProxyServerList.firstOrNull()?.id
            ?: settings.selectedProxyServerId

        return settings.copy(
            subscriptionGroups = restoredSubscriptionGroups,
            // Reconcile the id counters with the restored lists: the counters
            // live in preferences while these lists live in Room, and the two
            // writes are not atomic.  A stale counter would hand out an id that
            // already exists, and the REPLACE conflict strategy would silently
            // overwrite an existing row.
            nextSubscriptionGroupId = maxOf(
                settings.nextSubscriptionGroupId,
                (restoredSubscriptionGroups.maxOfOrNull { it.id } ?: 0) + 1,
            ),
            proxyServers = restoredProxyServerList,
            nextProxyServerId = maxOf(
                settings.nextProxyServerId,
                highestStoredServerId + 1,
            ),
            selectedProxyServerId = restoredSelectedProxyServerId,
            proxyRunning = false,
            routeRules = restoredRouteRules,
            nextRouteRuleId = maxOf(
                settings.nextRouteRuleId,
                (restoredRouteRules.maxOfOrNull { it.id } ?: 0) + 1,
            ),
            proxyAppListSelectedApps = proxyAppListSelectedApps.map { app -> app.packageKey },
        )
    }
}

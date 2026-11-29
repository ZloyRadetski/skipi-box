// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import app.skipi.app.home.ProxyHomeActionId
import app.skipi.app.home.ProxyHomeSortMode

/** Drag reordering needs several visible rows in the default sort. */
@Suppress("UNUSED_PARAMETER")
fun proxyHomeCanReorderServers(
    sortMode: ProxyHomeSortMode,
    searchQuery: String,
    visibleServerCount: Int,
): Boolean = sortMode == ProxyHomeSortMode.Default && visibleServerCount > 1

internal fun canDispatchHomeAction(
    actionId: ProxyHomeActionId,
    availableActions: Set<ProxyHomeActionId>,
    busyActions: Set<ProxyHomeActionId>,
    allowBusy: Boolean = false,
): Boolean = actionId in availableActions && (allowBusy || actionId !in busyActions)

internal fun canTestHomeGroup(
    groupEnabled: Boolean,
    serverCount: Int,
    availableActions: Set<ProxyHomeActionId>,
    busyActions: Set<ProxyHomeActionId>,
    isTestingLatency: Boolean = false,
): Boolean {
    return groupEnabled && serverCount > 0 && !isTestingLatency && canDispatchHomeAction(
        actionId = ProxyHomeActionId.TestGroup,
        availableActions = availableActions,
        busyActions = busyActions,
        allowBusy = false,
    )
}

internal fun canToggleHomePower(
    canToggleTunnel: Boolean,
    tunnelBusy: Boolean,
    isConnecting: Boolean,
    availableActions: Set<ProxyHomeActionId>,
    busyActions: Set<ProxyHomeActionId>,
): Boolean {
    val isBusy = tunnelBusy || isConnecting || ProxyHomeActionId.ToggleTunnel in busyActions
    return canToggleTunnel && !isBusy && canDispatchHomeAction(
        actionId = ProxyHomeActionId.ToggleTunnel,
        availableActions = availableActions,
        busyActions = busyActions,
        allowBusy = false,
    )
}

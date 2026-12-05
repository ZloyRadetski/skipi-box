// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import app.skipi.app.home.requiredActionId
import app.skipi.app.home.ProxyHomeAction
import app.skipi.app.home.ProxyHomeActionId
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.ProxyHomeUiState

internal fun canUseHomeAction(
    state: ProxyHomeUiState,
    actionId: ProxyHomeActionId,
    allowBusy: Boolean = false,
): Boolean = canDispatchHomeAction(
    actionId = actionId,
    availableActions = state.availableActions,
    busyActions = state.busyActions,
    allowBusy = allowBusy,
)

internal fun dispatchHomeIntent(
    state: ProxyHomeUiState,
    action: ProxyHomeAction,
    onAction: (ProxyHomeAction) -> Unit,
) {
    val actionId = action.requiredActionId()
    if (actionId == null) {
        onAction(action)
        return
    }
    if (!canUseHomeAction(state, actionId, allowBusy = actionId == ProxyHomeActionId.ToggleTunnel)) return
    if (action is ProxyHomeAction.ToggleTunnel && !state.canToggleTunnel) return
    val server = when (action) {
        is ProxyHomeAction.TestServer,
        is ProxyHomeAction.CopyServer,
        is ProxyHomeAction.OpenStrategyMemberPicker,
        is ProxyHomeAction.SelectStrategyMember,
        is ProxyHomeAction.MoveServer,
        is ProxyHomeAction.EditServer,
        is ProxyHomeAction.DeleteServer,
        is ProxyHomeAction.ShowServerQr -> state.servers.firstOrNull { it.id == action.serverIdOrNull() }
            ?: state.selectedServer?.takeIf { it.id == action.serverIdOrNull() }
        else -> null
    }
    val variantAvailable = when (action) {
        is ProxyHomeAction.AddServer -> action.kind in state.availableServerKinds
        is ProxyHomeAction.ImportServers -> action.source in state.availableImportSources
        is ProxyHomeAction.CopyServer -> action.format in state.availableCopyFormats && action.format in (server?.availableCopyFormats.orEmpty())
        is ProxyHomeAction.RunServerTool -> action.tool in state.availableServerTools
        is ProxyHomeAction.OpenStrategyMemberPicker,
        is ProxyHomeAction.SelectStrategyMember -> server?.isStrategyGroup == true
        is ProxyHomeAction.TestServer -> server?.canTest == true
        is ProxyHomeAction.MoveServer -> state.sortMode == ProxyHomeSortMode.Default && state.searchQuery.isBlank()
        is ProxyHomeAction.ReorderServer -> state.sortMode == ProxyHomeSortMode.Default &&
            action.fromServerId != action.toServerId &&
            state.servers.any { it.id == action.fromServerId } &&
            state.servers.any { it.id == action.toServerId }
        is ProxyHomeAction.DeleteServers -> action.serverIds.isNotEmpty()
        is ProxyHomeAction.SetServersPinned -> action.serverIds.isNotEmpty()
        is ProxyHomeAction.TestGroup -> state.groups.any { it.id == action.groupId && it.enabled && it.serverCount > 0 }
        is ProxyHomeAction.EditGroup -> action.groupId == null || state.groups.any { it.id == action.groupId && it.canEdit }
        is ProxyHomeAction.DeleteGroup -> state.groups.any { it.id == action.groupId && it.canDelete }
        is ProxyHomeAction.MoveGroup -> state.groups.any { it.id == action.groupId && it.canMove }
        is ProxyHomeAction.OpenExternalLink -> action.url.isNotBlank()
        else -> true
    }
    if (variantAvailable) onAction(action)
}

private fun ProxyHomeAction.serverIdOrNull(): String? = when (this) {
    is ProxyHomeAction.TestServer -> serverId
    is ProxyHomeAction.CopyServer -> id
    is ProxyHomeAction.OpenStrategyMemberPicker -> serverId
    is ProxyHomeAction.SelectStrategyMember -> serverId
    is ProxyHomeAction.MoveServer -> serverId
    is ProxyHomeAction.EditServer -> id
    is ProxyHomeAction.DeleteServer -> id
    is ProxyHomeAction.ShowServerQr -> id
    else -> null
}

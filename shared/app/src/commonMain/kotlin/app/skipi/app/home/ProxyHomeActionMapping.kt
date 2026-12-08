// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

internal fun ProxyHomeAction.isAvailableVariant(source: ProxyHomeInput): Boolean = when (this) {
    is ProxyHomeAction.AddServer -> this.kind in source.availableServerKinds
    is ProxyHomeAction.ImportServers -> this.source in source.availableImportSources
    is ProxyHomeAction.CopyServer -> this.format in source.availableCopyFormats &&
        source.servers.firstOrNull { it.id == this.id }?.availableCopyFormats?.contains(this.format) == true
    is ProxyHomeAction.RunServerTool -> this.tool in source.availableServerTools
    is ProxyHomeAction.OpenStrategyMemberPicker -> source.servers.any { it.id == this.serverId && it.isStrategyGroup }
    is ProxyHomeAction.SelectStrategyMember -> source.servers.any { it.id == this.serverId && it.isStrategyGroup }
    is ProxyHomeAction.ReorderServer -> source.sortMode == ProxyHomeSortMode.Default &&
        fromServerId != toServerId &&
        source.servers.any { it.id == fromServerId } &&
        source.servers.any { it.id == toServerId }
    else -> true
}

internal fun ProxyHomeAction.toEffect(state: ProxyHomeUiState): ProxyHomeEffect = when (this) {
    is ProxyHomeAction.SelectGroup,
    is ProxyHomeAction.SetSearchQuery,
    is ProxyHomeAction.SetSearchVisible,
    is ProxyHomeAction.ToggleSubscriptionExpanded,
    is ProxyHomeAction.ToggleSection,
    ProxyHomeAction.DismissMessage,
    is ProxyHomeAction.ToggleServerMark,
    ProxyHomeAction.MarkAllServers,
    ProxyHomeAction.ClearServerMarks -> error("Local actions do not produce a platform effect")
    ProxyHomeAction.ToggleTunnel -> ProxyHomeEffect.ToggleTunnel
    is ProxyHomeAction.SelectServer -> ProxyHomeEffect.SelectServer(serverId)
    is ProxyHomeAction.TestServer -> ProxyHomeEffect.TestServer(serverId)
    is ProxyHomeAction.TestConnection -> ProxyHomeEffect.TestConnection(serverId)
    is ProxyHomeAction.TestVisibleServers -> ProxyHomeEffect.TestVisibleServers(serverIds.distinct())
    ProxyHomeAction.TestAllVisibleServers -> ProxyHomeEffect.TestVisibleServers(state.servers.map { it.id })
    is ProxyHomeAction.TestGroup -> ProxyHomeEffect.TestGroup(groupId)
    ProxyHomeAction.CancelLatencyTests -> ProxyHomeEffect.CancelLatencyTests
    is ProxyHomeAction.RefreshSubscription -> ProxyHomeEffect.RefreshSubscription(id)
    ProxyHomeAction.RefreshAllSubscriptions -> ProxyHomeEffect.RefreshAllSubscriptions
    is ProxyHomeAction.PingSubscription -> ProxyHomeEffect.PingSubscription(id)
    is ProxyHomeAction.ToggleSubscriptionEnabled -> ProxyHomeEffect.ToggleSubscriptionEnabled(id)
    is ProxyHomeAction.AddServer -> ProxyHomeEffect.AddServer(kind)
    ProxyHomeAction.AddSubscription -> ProxyHomeEffect.AddSubscription
    is ProxyHomeAction.ImportServers -> ProxyHomeEffect.ImportServers(source)
    is ProxyHomeAction.EditServer -> ProxyHomeEffect.EditServer(id)
    is ProxyHomeAction.DeleteServer -> ProxyHomeEffect.DeleteServer(id)
    is ProxyHomeAction.DeleteServers -> ProxyHomeEffect.DeleteServers(serverIds.distinct())
    is ProxyHomeAction.SetServersPinned -> ProxyHomeEffect.SetServersPinned(serverIds.distinct(), pinned)
    is ProxyHomeAction.SetSectionEdits -> ProxyHomeEffect.SetSectionEdits(groupId, edits)
    is ProxyHomeAction.ShowServerQr -> ProxyHomeEffect.ShowServerQr(id)
    is ProxyHomeAction.CopyServer -> ProxyHomeEffect.CopyServer(id, format)
    is ProxyHomeAction.EditSubscription -> ProxyHomeEffect.EditSubscription(id)
    is ProxyHomeAction.EditGroup -> ProxyHomeEffect.EditGroup(groupId)
    is ProxyHomeAction.DeleteGroup -> ProxyHomeEffect.DeleteGroup(groupId)
    is ProxyHomeAction.MoveGroup -> ProxyHomeEffect.MoveGroup(groupId, offset)
    is ProxyHomeAction.MoveServer -> ProxyHomeEffect.MoveServer(serverId, offset)
    is ProxyHomeAction.ReorderServer -> ProxyHomeEffect.ReorderServer(fromServerId, toServerId)
    is ProxyHomeAction.OpenStrategyMemberPicker -> ProxyHomeEffect.OpenStrategyMemberPicker(serverId)
    is ProxyHomeAction.SelectStrategyMember -> ProxyHomeEffect.SelectStrategyMember(serverId, memberId)
    is ProxyHomeAction.SetSort -> ProxyHomeEffect.SetSort(mode)
    is ProxyHomeAction.RunServerTool -> ProxyHomeEffect.RunServerTool(tool)
    is ProxyHomeAction.OpenExternalLink -> ProxyHomeEffect.OpenExternalLink(url)
}

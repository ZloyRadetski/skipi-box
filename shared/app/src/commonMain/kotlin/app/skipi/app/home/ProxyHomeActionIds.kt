// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

/** The platform capability an action needs; null for an action the shared screen handles by itself. */
fun ProxyHomeAction.requiredActionId(): ProxyHomeActionId? = when (this) {
    is ProxyHomeAction.SelectGroup,
    is ProxyHomeAction.SetSearchQuery,
    is ProxyHomeAction.SetSearchVisible,
    is ProxyHomeAction.ToggleSubscriptionExpanded,
    is ProxyHomeAction.ToggleSection,
    ProxyHomeAction.DismissMessage,
    is ProxyHomeAction.ToggleServerMark,
    ProxyHomeAction.MarkAllServers,
    ProxyHomeAction.ClearServerMarks -> null
    ProxyHomeAction.ToggleTunnel -> ProxyHomeActionId.ToggleTunnel
    is ProxyHomeAction.SelectServer -> ProxyHomeActionId.SelectServer
    is ProxyHomeAction.TestServer -> ProxyHomeActionId.TestServer
    is ProxyHomeAction.TestConnection -> ProxyHomeActionId.TestConnection
    is ProxyHomeAction.TestVisibleServers,
    ProxyHomeAction.TestAllVisibleServers -> ProxyHomeActionId.TestVisibleServers
    is ProxyHomeAction.TestGroup -> ProxyHomeActionId.TestGroup
    ProxyHomeAction.CancelLatencyTests -> ProxyHomeActionId.CancelLatencyTests
    is ProxyHomeAction.RefreshSubscription -> ProxyHomeActionId.RefreshSubscription
    ProxyHomeAction.RefreshAllSubscriptions -> ProxyHomeActionId.RefreshAllSubscriptions
    is ProxyHomeAction.PingSubscription -> ProxyHomeActionId.PingSubscription
    is ProxyHomeAction.ToggleSubscriptionEnabled -> ProxyHomeActionId.ToggleSubscriptionEnabled
    is ProxyHomeAction.AddServer -> ProxyHomeActionId.AddServer
    ProxyHomeAction.AddSubscription -> ProxyHomeActionId.AddSubscription
    is ProxyHomeAction.ImportServers -> ProxyHomeActionId.ImportServers
    is ProxyHomeAction.EditServer -> ProxyHomeActionId.EditServer
    is ProxyHomeAction.DeleteServer,
    is ProxyHomeAction.DeleteServers -> ProxyHomeActionId.DeleteServer
    is ProxyHomeAction.SetServersPinned -> ProxyHomeActionId.PinServer
    is ProxyHomeAction.SetSectionEdits -> ProxyHomeActionId.EditSections
    is ProxyHomeAction.ShowServerQr -> ProxyHomeActionId.ShowServerQr
    is ProxyHomeAction.CopyServer -> ProxyHomeActionId.CopyServer
    is ProxyHomeAction.EditSubscription -> ProxyHomeActionId.EditSubscription
    is ProxyHomeAction.EditGroup -> ProxyHomeActionId.EditGroup
    is ProxyHomeAction.DeleteGroup -> ProxyHomeActionId.DeleteGroup
    is ProxyHomeAction.MoveGroup -> ProxyHomeActionId.MoveGroup
    is ProxyHomeAction.MoveServer -> ProxyHomeActionId.MoveServer
    is ProxyHomeAction.ReorderServer -> ProxyHomeActionId.ReorderServer
    is ProxyHomeAction.OpenStrategyMemberPicker -> ProxyHomeActionId.OpenStrategyMemberPicker
    is ProxyHomeAction.SelectStrategyMember -> ProxyHomeActionId.SelectStrategyMember
    is ProxyHomeAction.SetSort -> ProxyHomeActionId.SetSort
    is ProxyHomeAction.RunServerTool -> ProxyHomeActionId.RunServerTool
    is ProxyHomeAction.OpenExternalLink -> ProxyHomeActionId.OpenExternalLink
}

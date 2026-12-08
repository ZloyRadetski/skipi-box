// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.theme.customColorIfEnabled
import app.skipi.app.home.ProxyHomeActionId
import java.awt.Desktop
import app.skipi.app.home.proxyHomeProtocolColors
import app.skipi.app.home.ProxyServerSummary
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.ProxyHomeDisplayOptions
import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyHomeConnectionMode
import app.skipi.app.home.proxyHomeButtonSizeFromSetting
import app.skipi.app.home.proxyHomeButtonPositionFromSettings
import app.skipi.app.home.ProxyHomeServerTool

/** Capabilities backed by concrete Desktop callbacks and current subscription rows. */
internal data class DesktopProxyHomeActionCapabilities(
    val actions: Set<ProxyHomeActionId>,
    val serverTools: Set<ProxyHomeServerTool>,
)

internal fun desktopProxyHomeActionCapabilities(
    subscriptions: List<DesktopStoredSubscription>,
    onRefreshAllSubscriptions: (() -> Unit)?,
    onDeleteDuplicateServers: ((Set<Int>) -> Unit)?,
    onDeleteInvalidServers: ((Set<Int>) -> Unit)?,
    onRestartService: (() -> Unit)? = null,
    onResetTunnel: (() -> Unit)? = null,
    onDeleteAllServers: ((Set<Int>) -> Unit)? = null,
    onSetSectionEdits: ((Int, features.subscription.SubscriptionSectionEdits) -> Unit)? = null,
): DesktopProxyHomeActionCapabilities {
    val serverTools = buildSet {
        if (onRefreshAllSubscriptions != null && subscriptions.any { it.url.isNotBlank() }) {
            add(ProxyHomeServerTool.UpdateSubscriptions)
        }
        if (onDeleteDuplicateServers != null) add(ProxyHomeServerTool.DeleteDuplicateServers)
        if (onDeleteInvalidServers != null) add(ProxyHomeServerTool.DeleteInvalidServers)
        if (onRestartService != null) add(ProxyHomeServerTool.RestartService)
        if (onResetTunnel != null) add(ProxyHomeServerTool.ResetTunnel)
        if (onDeleteAllServers != null) add(ProxyHomeServerTool.DeleteAllServers)
    }
    val actions = buildSet {
        if (ProxyHomeServerTool.UpdateSubscriptions in serverTools) {
            add(ProxyHomeActionId.RefreshAllSubscriptions)
        }
        if (serverTools.isNotEmpty()) add(ProxyHomeActionId.RunServerTool)
        if (onSetSectionEdits != null) add(ProxyHomeActionId.EditSections)
    }
    return DesktopProxyHomeActionCapabilities(actions = actions, serverTools = serverTools)
}

/** Actions the Home surface may dispatch, from the host capabilities and the current library contents. */
internal fun desktopProxyHomeAvailableActions(
    capabilityActions: Set<ProxyHomeActionId>,
    servers: List<ProxyServerSummary>,
    hasStrategyGroup: Boolean,
    subscriptions: List<DesktopStoredSubscription>,
    groupCatalog: DesktopProxyGroupCatalog,
    canToggleTunnel: Boolean,
    hasCancelableLatencyTests: Boolean,
    canTestConnection: Boolean = false,
    pingingSubscriptionIds: Set<Int>,
    updatingSubscription: Boolean,
    sortMode: ProxyHomeSortMode,
): Set<ProxyHomeActionId> = buildSet {
    addAll(capabilityActions)
    addAll(
        setOf(
            ProxyHomeActionId.SelectServer,
            ProxyHomeActionId.AddServer,
            ProxyHomeActionId.AddSubscription,
            ProxyHomeActionId.ImportServers,
            ProxyHomeActionId.SetSort,
            ProxyHomeActionId.EditGroup,
        ),
    )
    if (canToggleTunnel) add(ProxyHomeActionId.ToggleTunnel)
    if (servers.isNotEmpty()) {
        add(ProxyHomeActionId.EditServer)
        add(ProxyHomeActionId.DeleteServer)
        add(ProxyHomeActionId.PinServer)
        add(ProxyHomeActionId.CopyServer)
    }
    if (servers.any { server -> ProxyHomeCopyFormat.QrCode in server.availableCopyFormats }) {
        add(ProxyHomeActionId.ShowServerQr)
    }
    if (hasCancelableLatencyTests) add(ProxyHomeActionId.CancelLatencyTests)
    if (canTestConnection) add(ProxyHomeActionId.TestConnection)
    if (hasStrategyGroup) {
        add(ProxyHomeActionId.OpenStrategyMemberPicker)
        add(ProxyHomeActionId.SelectStrategyMember)
    }
    if (servers.any(ProxyServerSummary::canTest)) {
        add(ProxyHomeActionId.TestServer)
        add(ProxyHomeActionId.TestVisibleServers)
        add(ProxyHomeActionId.TestGroup)
    }
    val canTestById = HashMap<String, Boolean>(servers.size)
    for (server in servers) canTestById.putIfAbsent(server.id, server.canTest)
    val pingableSubscription = subscriptions.any { subscription ->
        subscription.url.isNotBlank() &&
            groupCatalog.group(DesktopProxyGroupIds.subscription(subscription.id))
                ?.serverIds
                ?.any { serverId -> canTestById[serverId.toString()] == true } == true
    }
    if (pingableSubscription && pingingSubscriptionIds.isEmpty()) add(ProxyHomeActionId.PingSubscription)
    if (subscriptions.any { it.url.isNotBlank() } && !updatingSubscription) {
        add(ProxyHomeActionId.RefreshSubscription)
    }
    if (subscriptions.isNotEmpty()) {
        add(ProxyHomeActionId.ToggleSubscriptionEnabled)
        add(ProxyHomeActionId.EditSubscription)
        add(ProxyHomeActionId.DeleteGroup)
    }
    if (subscriptions.size > 1) add(ProxyHomeActionId.MoveGroup)
    if (sortMode == ProxyHomeSortMode.Default && servers.size > 1) {
        add(ProxyHomeActionId.MoveServer)
        add(ProxyHomeActionId.ReorderServer)
    }
    if (Desktop.isDesktopSupported()) add(ProxyHomeActionId.OpenExternalLink)
}

internal fun DesktopAppSettings.toProxyHomeDisplayOptions() = ProxyHomeDisplayOptions(
    connectionMode = when {
        connectionDisplayMode == 2 -> ProxyHomeConnectionMode.Legacy
        compactHome -> ProxyHomeConnectionMode.Compact
        else -> ProxyHomeConnectionMode.Classic
    },
    pinConnectionPanel = pinConnectionPanelOnHome,
    // The floating button is a phone layout feature: a value saved or restored earlier must not show it here.
    classicFloatingPowerButton = false,
    classicButtonSize = proxyHomeButtonSizeFromSetting(classicButtonSize ?: 1),
    floatingButtonPosition = proxyHomeButtonPositionFromSettings(floatingButtonX, floatingButtonY),
    showAllGroup = enableAllProxyGroup,
    showTunnelMemory = showTunnelMemory,
    showTunnelIp = showTunnelIp,
    maskTunnelIp = maskTunnelIp,
    latencyFastColor = customColorIfEnabled(customPingFastColor, customColorsEnabled),
    latencyMediumColor = customColorIfEnabled(customPingMediumColor, customColorsEnabled),
    latencySlowColor = customColorIfEnabled(customPingSlowColor, customColorsEnabled),
    latencyErrorColor = customColorIfEnabled(customStatusStoppedColor, customColorsEnabled),
    protocolColors = proxyHomeProtocolColors(
        vless = customColorIfEnabled(customProtocolVlessColor, customColorsEnabled),
        vmess = customColorIfEnabled(customProtocolVmessColor, customColorsEnabled),
        hysteria2 = customColorIfEnabled(customProtocolHysteria2Color, customColorsEnabled),
        trojan = customColorIfEnabled(customProtocolTrojanColor, customColorsEnabled),
        shadowsocks = customColorIfEnabled(customProtocolShadowsocksColor, customColorsEnabled),
        wireguard = customColorIfEnabled(customProtocolWireguardColor, customColorsEnabled),
        socks = customColorIfEnabled(customProtocolSocksColor, customColorsEnabled),
        http = customColorIfEnabled(customProtocolHttpColor, customColorsEnabled),
        strategy = customColorIfEnabled(customProtocolStrategyColor, customColorsEnabled),
        chain = customColorIfEnabled(customProtocolChainColor, customColorsEnabled),
        json = customColorIfEnabled(customProtocolJsonColor, customColorsEnabled),
        masque = customColorIfEnabled(customProtocolMasqueColor, customColorsEnabled),
    ),
)

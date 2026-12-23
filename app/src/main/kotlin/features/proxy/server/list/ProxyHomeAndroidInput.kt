// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import features.subscription.SubscriptionSectionEdits
import app.skipi.app.home.saturatingByteSum
import app.skipi.ui.theme.customColorIfEnabled
import app.AppState
import app.ProxyServerState
import app.SubscriptionGroupState
import app.ProxyServerLatencyTesting
import app.modes.ConnectionDisplayModeCompact
import app.modes.ConnectionDisplayModeLegacy
import app.skipi.app.home.ProxyGroupSummary
import app.skipi.app.home.ProxyHomeConnectionMode
import app.skipi.app.home.proxyHomeButtonSizeFromSetting
import app.skipi.app.home.proxyHomeButtonPositionFromSettings
import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyHomeTunnelIp
import app.skipi.app.home.ProxyHomeDisplayOptions
import app.skipi.app.home.ProxyHomeGroupKind
import app.skipi.app.home.ProxyHomeImportSource
import app.skipi.app.home.ProxyHomeInput
import app.skipi.app.home.ProxyHomeInputSnapshot
import app.skipi.app.home.ProxyHomeServerKind
import app.skipi.app.home.ProxyHomeServerTool
import app.skipi.app.home.proxyHomeProtocolColors
import app.skipi.app.home.ProxyServerSummary
import app.skipi.app.home.ProxySubscriptionSummary
import app.skipi.app.home.toProxyHomeInput
import app.skipi.app.home.withPinned
import app.skipi.app.home.proxyHomeServerHeadline
import app.skipi.app.home.proxyHomeServerSearchText
import app.skipi.app.home.proxyHomeServerSortKey
import app.skipi.app.home.proxyHomeSortModeFromAndroidValue
import app.activeTrafficConfig
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.UrlProxyServer
import features.proxy.server.model.getTransportDisplay
import features.subscription.DefaultSubscriptionGroupId
import platform.TunnelSnapshot

/**
 * The part of the Home input that costs a pass over every server: row summaries and group
 * memberships. It depends on the catalog and the selection, never on tunnel state.
 */
internal class ProxyHomeCatalog(
    val servers: List<ProxyServerSummary>,
    val groups: List<ProxyGroupSummary>,
)

internal fun AppState.toProxyHomeCatalog(
    groupState: ProxyServerListGroups,
    refreshingSubscriptionGroupIds: Set<Int> = emptySet(),
    pingingSubscriptionGroupIds: Set<Int> = emptySet(),
    presentationFormatter: ProxyServerListItemTextFormatter? = null,
): ProxyHomeCatalog {
    val selectedServerId = selectedProxyServerId
    // Shared Home owns presentation sorting. Keep canonical remarks in sortKey below so
    // flag-stripped display titles cannot change the platform's name-sort order.
    val visibleServers = groupState.visibleServers
    val serverSummaries = visibleServers.map { server ->
        server.toProxyHomeSummary(
            selectedServerId = selectedServerId,
            groupName = groupState.groupNames[server.groupId].orEmpty(),
            allServers = visibleServers,
            presentationFormatter = presentationFormatter,
        )
    }
    val groups = groupState.homeGroupMemberships.map { membership ->
        val subscriptionGroup = subscriptionGroups.firstOrNull { group -> group.id == membership.id }
        val kind = when {
            membership.id == AllProxyGroupId -> ProxyHomeGroupKind.All
            membership.id == AutoBalancerGroupId -> ProxyHomeGroupKind.AutoBalancer
            subscriptionGroup?.url?.isNotBlank() == true -> ProxyHomeGroupKind.Subscription
            subscriptionGroup != null -> ProxyHomeGroupKind.Manual
            else -> ProxyHomeGroupKind.Other
        }
        ProxyGroupSummary(
            id = membership.id.toString(),
            title = membership.title,
            serverCount = membership.serverCount,
            enabled = subscriptionGroup?.enabled ?: true,
            serverIds = membership.serverIds.mapTo(linkedSetOf(), Int::toString),
            canEdit = subscriptionGroup != null && !subscriptionGroup.builtIn,
            canDelete = subscriptionGroup != null && !subscriptionGroup.builtIn,
            canMove = subscriptionGroup != null && !subscriptionGroup.builtIn && membership.id != DefaultSubscriptionGroupId,
            subscription = subscriptionGroup
                ?.takeIf { group -> group.url.isNotBlank() }
                ?.toProxyHomeSubscription(
                    serverCount = membership.serverCount,
                    refreshing = subscriptionGroup.id in refreshingSubscriptionGroupIds,
                    pinging = subscriptionGroup.id in pingingSubscriptionGroupIds,
                ),
            kind = kind,
            sections = subscriptionGroup?.sections.orEmpty(),
            sectionEdits = subscriptionGroup?.sectionEdits ?: SubscriptionSectionEdits(),
        )
    }
    return ProxyHomeCatalog(servers = serverSummaries, groups = groups)
}

/** Maps Android's persisted/runtime state into the platform-neutral Home input. */
internal fun AppState.toProxyHomeInput(
    groupState: ProxyServerListGroups,
    tunnelSnapshot: TunnelSnapshot,
    tunnelBusy: Boolean,
    isTestingLatency: Boolean,
    refreshingSubscriptionGroupIds: Set<Int> = emptySet(),
    pingingSubscriptionGroupIds: Set<Int> = emptySet(),
    presentationFormatter: ProxyServerListItemTextFormatter? = null,
    runtimeOutboundMetric: String? = null,
    tunnelIp: ProxyHomeTunnelIp? = null,
    catalog: ProxyHomeCatalog = toProxyHomeCatalog(
        groupState = groupState,
        refreshingSubscriptionGroupIds = refreshingSubscriptionGroupIds,
        pingingSubscriptionGroupIds = pingingSubscriptionGroupIds,
        presentationFormatter = presentationFormatter,
    ),
): ProxyHomeInput {
    val selectedServerId = selectedProxyServerId
    val visibleServers = groupState.visibleServers
    val serverSummaries = catalog.servers
    val groups = catalog.groups
    val selectedServer = proxyServers.firstOrNull { server -> server.id == selectedServerId }
    return ProxyHomeInputSnapshot(
        tunnelSnapshot = tunnelSnapshot,
        selectedServerId = selectedServerId.toString().takeIf { selectedServerId > 0 },
        selectedServerTitle = selectedServer?.toProxyHomeSummary(
            selectedServerId = selectedServerId,
            groupName = groupState.groupNames[selectedServer.groupId].orEmpty(),
            allServers = visibleServers,
            presentationFormatter = presentationFormatter,
        )?.title.orEmpty(),
        hasSelectedServer = selectedServer != null,
        activeProfileName = activeTrafficConfig()?.name?.takeIf(String::isNotBlank),
        tunnelBusy = tunnelBusy,
        groups = groups,
        servers = serverSummaries.withPinned(pinnedProxyServerIds),
        hasSubscriptions = subscriptionGroups.any { group -> group.url.isNotBlank() },
        isTestingLatency = isTestingLatency,
        sortMode = proxyHomeSortModeFromAndroidValue(proxyServerListSort),
        searchEnabled = showServerSearch,
        subscriptionSwipeEnabled = enableSubscriptionSwipe,
        displayOptions = ProxyHomeDisplayOptions(
            connectionMode = when (connectionDisplayMode) {
                ConnectionDisplayModeCompact -> ProxyHomeConnectionMode.Compact
                ConnectionDisplayModeLegacy -> ProxyHomeConnectionMode.Legacy
                else -> ProxyHomeConnectionMode.Classic
            },
            pinConnectionPanel = pinConnectionPanelOnHome,
            classicFloatingPowerButton = classicShowFloatingPowerButton,
            classicButtonSize = proxyHomeButtonSizeFromSetting(classicButtonSize),
            floatingButtonPosition = proxyHomeButtonPositionFromSettings(floatingButtonX, floatingButtonY),
            showAllGroup = enableAllProxyGroup,
            showTunnelMemory = showTunnelMemoryOnHome,
            showTunnelIp = showTunnelIpOnHome,
            maskTunnelIp = maskTunnelIpOnHome,
            protocolColors = proxyHomeProtocolColors(
                vless = customColorIfEnabled(customProtocolVlessColor, enableCustomColors),
                vmess = customColorIfEnabled(customProtocolVmessColor, enableCustomColors),
                hysteria2 = customColorIfEnabled(customProtocolHysteria2Color, enableCustomColors),
                trojan = customColorIfEnabled(customProtocolTrojanColor, enableCustomColors),
                shadowsocks = customColorIfEnabled(customProtocolShadowsocksColor, enableCustomColors),
                wireguard = customColorIfEnabled(customProtocolWireguardColor, enableCustomColors),
                socks = customColorIfEnabled(customProtocolSocksColor, enableCustomColors),
                http = customColorIfEnabled(customProtocolHttpColor, enableCustomColors),
                strategy = customColorIfEnabled(customProtocolStrategyColor, enableCustomColors),
                chain = customColorIfEnabled(customProtocolChainColor, enableCustomColors),
                json = customColorIfEnabled(customProtocolJsonColor, enableCustomColors),
                masque = customColorIfEnabled(customProtocolMasqueColor, enableCustomColors),
            ),
            latencyFastColor = customColorIfEnabled(customPingFastColor, enableCustomColors),
            latencyMediumColor = customColorIfEnabled(customPingMediumColor, enableCustomColors),
            latencySlowColor = customColorIfEnabled(customPingSlowColor, enableCustomColors),
            latencyErrorColor = customColorIfEnabled(customStatusStoppedColor, enableCustomColors),
        ),
        runtimeOutboundMetric = runtimeOutboundMetric,
        tunnelIp = tunnelIp,
        availableImportSources = setOf(
            ProxyHomeImportSource.QrCode,
            ProxyHomeImportSource.Clipboard,
            ProxyHomeImportSource.File,
        ),
        availableCopyFormats = buildSet {
            add(ProxyHomeCopyFormat.FullJson)
            if (visibleServers.any { server -> server.server is UrlProxyServer<*> }) {
                add(ProxyHomeCopyFormat.Url)
                add(ProxyHomeCopyFormat.QrCode)
            }
        },
        availableServerKinds = setOf(
            ProxyHomeServerKind.Http,
            ProxyHomeServerKind.Vmess,
            ProxyHomeServerKind.Vless,
            ProxyHomeServerKind.Trojan,
            ProxyHomeServerKind.Shadowsocks,
            ProxyHomeServerKind.Socks,
            ProxyHomeServerKind.Hysteria2,
            ProxyHomeServerKind.Masque,
            ProxyHomeServerKind.Naive,
            ProxyHomeServerKind.Wireguard,
            ProxyHomeServerKind.AmneziaWg,
            ProxyHomeServerKind.StrategyGroup,
            ProxyHomeServerKind.ChainProxy,
            ProxyHomeServerKind.Custom,
        ),
        availableServerTools = setOf(
            ProxyHomeServerTool.RestartService,
            ProxyHomeServerTool.ResetTunnel,
            ProxyHomeServerTool.UpdateSubscriptions,
            ProxyHomeServerTool.DeleteDuplicateServers,
            ProxyHomeServerTool.DeleteInvalidServers,
            ProxyHomeServerTool.DeleteAllServers,
        ),
    ).toProxyHomeInput()
}

private fun ProxyServerState.toProxyHomeSummary(
    selectedServerId: Int,
    groupName: String,
    allServers: List<ProxyServerState>,
    presentationFormatter: ProxyServerListItemTextFormatter?,
): ProxyServerSummary {
    val info = server.getInfo()
    val headline = proxyHomeServerHeadline(
        remarks = info.remarks,
        protocol = info.protocol,
        serverId = id,
        isStrategyGroup = server is StrategyGroup,
    )
    return ProxyServerSummary(
        id = id.toString(),
        title = headline.title,
        address = presentationFormatter?.displayOf(this, allServers)?.summary ?: info.address,
        protocol = info.protocol,
        selected = id == selectedServerId,
        flag = headline.flag,
        transport = server.getTransportDisplay(),
        availableCopyFormats = if (server is UrlProxyServer<*>) {
            setOf(ProxyHomeCopyFormat.Url, ProxyHomeCopyFormat.FullJson, ProxyHomeCopyFormat.QrCode)
        } else {
            setOf(ProxyHomeCopyFormat.FullJson)
        },
        isStrategyGroup = server is StrategyGroup,
        groupId = groupId.toString(),
        searchText = proxyHomeServerSearchText(
            title = headline.title,
            remarks = info.remarks,
            address = info.address,
            protocol = info.protocol,
            groupName = groupName,
        ),
        sortKey = proxyHomeServerSortKey(remarks = info.remarks, title = headline.title),
    ).withLatency(latency)
}

/** The only part of a row a ping result changes. */
internal fun ProxyServerSummary.withLatency(latency: String): ProxyServerSummary {
    val latencyText = latency.trim()
    val latencyTesting = latencyText == ProxyServerLatencyTesting
    val latencyUnavailable = latencyText.isBlank() || latencyText.startsWith("-") ||
        listOf("Failed", "Timeout", "Error").any { marker -> latencyText.contains(marker, ignoreCase = true) }
    val latencyMs = if (latencyTesting || latencyUnavailable) null else {
        HomeLatencyNumber.find(latencyText)?.value?.toIntOrNull()?.toLong()
    }
    val latencyError = !latencyTesting && latencyText.isNotBlank() && (latencyUnavailable || latencyMs == null)
    return copy(
        latencyMs = latencyMs,
        latencyError = latencyError,
        latencyErrorText = latencyText.takeIf { latencyError },
        latencyTesting = latencyTesting,
    )
}

private fun SubscriptionGroupState.toProxyHomeSubscription(
    serverCount: Int,
    refreshing: Boolean,
    pinging: Boolean,
): ProxySubscriptionSummary = ProxySubscriptionSummary(
    id = id.toString(),
    title = profileTitle.takeIf(String::isNotBlank) ?: name,
    serverCount = serverCount,
    enabled = enabled,
    refreshing = refreshing,
    pinging = pinging,
    canCancelPing = true,
    usedBytes = saturatingByteSum(trafficUploadBytes, trafficDownloadBytes),
    totalBytes = trafficTotalBytes.takeIf { bytes -> bytes > 0 && bytes < UnlimitedSubscriptionTrafficThreshold },
    updateIntervalHours = updateInterval.takeIf { url.isNotBlank() && it.isNotBlank() },
    expireAtSeconds = trafficExpireAtSeconds.takeIf { it > 0 },
    description = null,
    announcement = announce.takeIf(String::isNotBlank),
    announcementUrl = announceUrl.takeIf(String::isNotBlank),
    supportUrl = supportUrl.takeIf(String::isNotBlank)
        ?: supportEmail.takeIf(String::isNotBlank)?.let { email -> "mailto:$email" },
    siteUrl = profileWebPageUrl.takeIf(String::isNotBlank),
    lastUpdatedAtMillis = lastUpdatedAtMillis.takeIf { it > 0 },
)

private const val UnlimitedSubscriptionTrafficThreshold = Long.MAX_VALUE / 2L
private val HomeLatencyNumber = Regex("\\d+")

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import features.subscription.SubscriptionSection
import features.subscription.SubscriptionSectionEdits
import kotlin.time.TimeMark
import platform.TunnelPhase
import platform.TunnelSnapshot

enum class ProxyHomeConnectionMode {
    Classic,
    Compact,

    /** The connection card used before the redesign. */
    Legacy,
}

/** Size of the classic connection button. Medium is the default. */
enum class ProxyHomeButtonSize {
    Small,
    Medium,
    Large,
    Giant,
}

/** Maps the stored numeric setting (0 small .. 3 giant); anything unknown is the default medium size. */
fun proxyHomeButtonSizeFromSetting(value: Int): ProxyHomeButtonSize = when (value) {
    0 -> ProxyHomeButtonSize.Small
    2 -> ProxyHomeButtonSize.Large
    3 -> ProxyHomeButtonSize.Giant
    else -> ProxyHomeButtonSize.Medium
}

/**
 * Where the floating button rests: [x] from start to end and [y] from top to bottom, as shares of the room it can
 * move in, so a place saved on one screen size or text direction keeps its meaning on another.
 */
data class ProxyHomeButtonPosition(val x: Float, val y: Float) {
    companion object {
        val BottomEnd = ProxyHomeButtonPosition(1f, 1f)

        /** The corners and side middles the button sticks to when it is dropped nearby. */
        val StickyZones: List<ProxyHomeButtonPosition> = listOf(0f, 0.5f, 1f).flatMap { y ->
            listOf(0f, 0.5f, 1f).map { x -> ProxyHomeButtonPosition(x, y) }
        } - ProxyHomeButtonPosition(0.5f, 0.5f)
    }
}

/** Each stored axis that is not a share of the screen takes its default. */
fun proxyHomeButtonPositionFromSettings(x: Float, y: Float) = ProxyHomeButtonPosition(
    x = app.modes.normalizeFloatingButtonFraction(x),
    y = app.modes.normalizeFloatingButtonFraction(y),
)

/** Public address of the active tunnel and the flag emoji of its country, when resolved. */
data class ProxyHomeTunnelIp(val value: String, val flag: String? = null)

data class ProxyHomeDisplayOptions(
    val connectionMode: ProxyHomeConnectionMode = ProxyHomeConnectionMode.Classic,
    val pinConnectionPanel: Boolean = false,
    val classicFloatingPowerButton: Boolean = false,
    val classicButtonSize: ProxyHomeButtonSize = ProxyHomeButtonSize.Medium,
    val floatingButtonPosition: ProxyHomeButtonPosition = ProxyHomeButtonPosition.BottomEnd,
    val showAllGroup: Boolean = false,
    val showTunnelMemory: Boolean = false,
    /** Show the tunnel's public IP tile in the connection panel. */
    val showTunnelIp: Boolean = true,
    val maskTunnelIp: Boolean = false,
    /** Optional host customizations, encoded using Compose's packed ARGB Long representation. */
    val latencyFastColor: Long? = null,
    val latencyMediumColor: Long? = null,
    val latencySlowColor: Long? = null,
    val latencyErrorColor: Long? = null,
    /** Per-protocol chip colors, see [proxyHomeProtocolColors]. */
    val protocolColors: Map<String, Long> = emptyMap(),
)

/**
 * Host-owned snapshot used to render Home. The host remains the source of truth for tunnel,
 * server, group, subscription, and persisted preference data.
 */
data class ProxyHomeInput(
    val tunnelSnapshot: TunnelSnapshot = TunnelSnapshot(),
    /** When the current connection began, from the host's [ConnectionClock]; null when unknown. */
    val connectedSince: TimeMark? = null,
    val selectedServerId: String? = null,
    val selectedServerTitle: String = "",
    val activeProfileName: String? = null,
    val canToggleTunnel: Boolean = false,
    val tunnelBusy: Boolean = false,
    val groups: List<ProxyGroupSummary> = emptyList(),
    /** Raw host order; shared Home applies [sortMode] using canonical [ProxyServerSummary.sortKey]. */
    val servers: List<ProxyServerSummary> = emptyList(),
    val isTestingLatency: Boolean = false,
    val statusMessage: String? = null,
    val isStatusError: Boolean = false,
    val sortMode: ProxyHomeSortMode = ProxyHomeSortMode.Default,
    val searchEnabled: Boolean = true,
    val subscriptionSwipeEnabled: Boolean = true,
    val displayOptions: ProxyHomeDisplayOptions = ProxyHomeDisplayOptions(),
    val runtimeOutboundMetric: String? = null,
    val tunnelIp: ProxyHomeTunnelIp? = null,
    val availableActions: Set<ProxyHomeActionId> = emptySet(),
    val availableImportSources: Set<ProxyHomeImportSource> = emptySet(),
    val availableCopyFormats: Set<ProxyHomeCopyFormat> = emptySet(),
    val availableServerKinds: Set<ProxyHomeServerKind> = emptySet(),
    val availableServerTools: Set<ProxyHomeServerTool> = emptySet(),
)

/** Local, presentation-only state that should survive host snapshot refreshes. */
data class ProxyHomePresentation(
    val selectedGroupId: String? = null,
    val searchQuery: String = "",
    val isSearchVisible: Boolean = false,
    val collapsedSubscriptionGroupIds: Set<String> = emptySet(),
    /** Sections opened (true) or closed this session, by group id; they win over what the group's edits keep. */
    val expandedSectionIds: Map<String, Map<String, Boolean>> = emptyMap(),
    /** Servers picked for a joint action; the screen is in selection mode while this is not empty. */
    val markedServerIds: Set<String> = emptySet(),
)

/** Reduces Home presentation actions without host or Compose dependencies. */
fun reduceProxyHomePresentation(
    presentation: ProxyHomePresentation,
    action: ProxyHomeAction,
    searchEnabled: Boolean = true,
): ProxyHomePresentation = when (action) {
    is ProxyHomeAction.SelectGroup -> presentation.copy(selectedGroupId = action.groupId)
    is ProxyHomeAction.SetSearchQuery -> presentation.copy(searchQuery = action.query)
    is ProxyHomeAction.SetSearchVisible -> presentation.copy(isSearchVisible = action.visible && searchEnabled)
    else -> presentation
}

data class ProxyServerSummary(
    val id: String,
    val title: String,
    val address: String,
    val protocol: String,
    val selected: Boolean = false,
    val flag: String? = null,
    val transport: String? = null,
    val latencyMs: Long? = null,
    val latencyError: Boolean = false,
    val latencyTesting: Boolean = false,
    val canTest: Boolean = true,
    val availableCopyFormats: Set<ProxyHomeCopyFormat> = emptySet(),
    val isStrategyGroup: Boolean = false,
    val groupId: String? = null,
    val searchText: String? = null,
    val sortKey: String? = null,
    val latencyErrorText: String? = null,
    /** Kept at the top of its list in every sort order. */
    val pinned: Boolean = false,
)

/** Marks the servers whose IDs the host keeps as pinned. */
fun List<ProxyServerSummary>.withPinned(pinnedIds: Set<Int>): List<ProxyServerSummary> =
    if (pinnedIds.isEmpty()) this
    else map { server -> if (server.id.toIntOrNull() in pinnedIds) server.copy(pinned = true) else server }

enum class ProxyHomeGroupKind {
    All,
    Manual,
    Subscription,
    AutoBalancer,
    Other,
}

data class ProxyGroupSummary(
    val id: String,
    val title: String,
    val serverCount: Int,
    val enabled: Boolean,
    /** Null means membership is derived from [ProxyServerSummary.groupId]. */
    val serverIds: Set<String>? = null,
    val canEdit: Boolean = false,
    val canDelete: Boolean = false,
    val canMove: Boolean = false,
    /** Subscription data has one owner: its group summary. */
    val subscription: ProxySubscriptionSummary? = null,
    val kind: ProxyHomeGroupKind = ProxyHomeGroupKind.Other,
    /** The provider's sections of this group's servers. */
    val sections: List<SubscriptionSection> = emptyList(),
    /** The user's changes to [sections]. */
    val sectionEdits: SubscriptionSectionEdits = SubscriptionSectionEdits(),
)

data class ProxySubscriptionSummary(
    val id: String,
    val title: String,
    val serverCount: Int,
    val enabled: Boolean,
    val refreshing: Boolean,
    val usedBytes: Long = 0,
    val totalBytes: Long? = null,
    val updateIntervalHours: String? = null,
    val expireAtSeconds: Long? = null,
    val description: String? = null,
    val announcement: String? = null,
    val announcementUrl: String? = null,
    val supportUrl: String? = null,
    val siteUrl: String? = null,
    val lastUpdatedAtMillis: Long? = null,
    /** A latency check is actively running for this subscription's servers. */
    val pinging: Boolean = false,
    /** Repeating the ping action cancels this subscription's active latency check. */
    val canCancelPing: Boolean = false,
)

enum class ProxyConnectionPhase {
    Connected,
    Connecting,
    Disconnected,
}

/** A platform-neutral local failure code; the shared UI supplies the localized text. */
enum class ProxyHomeLocalError {
    Unavailable,
    VariantUnavailable,
    OperationFailed,
}

enum class ProxyHomeSortMode {
    Default,
    Name,
    Latency,
    Protocol,
}

enum class ProxyHomeServerKind {
    Http,
    Vmess,
    Vless,
    Trojan,
    Shadowsocks,
    Socks,
    Hysteria2,
    Masque,
    Naive,
    Wireguard,
    AmneziaWg,
    StrategyGroup,
    ChainProxy,
    Custom,
}

enum class ProxyHomeImportSource {
    ManualInput,
    QrCode,
    Clipboard,
    File,
}

enum class ProxyHomeCopyFormat {
    Url,
    FullJson,
    QrCode,
}

enum class ProxyHomeServerTool {
    RestartService,
    ResetTunnel,
    UpdateSubscriptions,
    DeleteDuplicateServers,
    DeleteInvalidServers,
    DeleteAllServers,
}

/** Explicit capabilities supplied by a host; commands without a capability are rejected. */
enum class ProxyHomeActionId {
    EditSections,
    ToggleTunnel,
    SelectServer,
    TestServer,
    TestConnection,
    TestVisibleServers,
    PinServer,
    TestGroup,
    CancelLatencyTests,
    RefreshSubscription,
    RefreshAllSubscriptions,
    PingSubscription,
    ToggleSubscriptionEnabled,
    AddServer,
    AddSubscription,
    ImportServers,
    EditServer,
    DeleteServer,
    ShowServerQr,
    CopyServer,
    EditSubscription,
    EditGroup,
    DeleteGroup,
    MoveGroup,
    MoveServer,
    ReorderServer,
    OpenStrategyMemberPicker,
    SelectStrategyMember,
    SetSort,
    RunServerTool,
    OpenExternalLink,
}

data class ProxyHomePageUiState(
    val group: ProxyGroupSummary,
    val servers: List<ProxyServerSummary>,
    val subscription: ProxySubscriptionSummary?,
    val subscriptionExpanded: Boolean,
    /** [servers] split into sections; null when the group has none to show. */
    val serverSections: ProxyHomeServerSections? = null,
)

/** UI state is derived from the authoritative host input plus local presentation state. */
data class ProxyHomeUiState(
    val tunnelSnapshot: TunnelSnapshot,
    val connectedSince: TimeMark? = null,
    val selectedServerId: String?,
    /** Selected server projected from the full input, even when search/group filters hide it. */
    val selectedServer: ProxyServerSummary?,
    val selectedServerTitle: String,
    val activeProfileName: String?,
    val canToggleTunnel: Boolean,
    val tunnelBusy: Boolean,
    val groups: List<ProxyGroupSummary>,
    val selectedGroupId: String?,
    val servers: List<ProxyServerSummary>,
    val subscription: ProxySubscriptionSummary?,
    val pages: List<ProxyHomePageUiState> = emptyList(),
    val isTestingLatency: Boolean,
    val searchQuery: String,
    val isSearchVisible: Boolean,
    val searchEnabled: Boolean,
    val subscriptionSwipeEnabled: Boolean,
    val displayOptions: ProxyHomeDisplayOptions = ProxyHomeDisplayOptions(),
    val sortMode: ProxyHomeSortMode,
    val runtimeOutboundMetric: String?,
    val tunnelIp: ProxyHomeTunnelIp? = null,
    val statusMessage: String?,
    val isStatusError: Boolean,
    val localError: ProxyHomeLocalError?,
    val availableActions: Set<ProxyHomeActionId>,
    val availableImportSources: Set<ProxyHomeImportSource>,
    val availableCopyFormats: Set<ProxyHomeCopyFormat>,
    val availableServerKinds: Set<ProxyHomeServerKind>,
    val availableServerTools: Set<ProxyHomeServerTool>,
    val busyActions: Set<ProxyHomeActionId>,
    val rejectedAction: ProxyHomeActionId?,
    val markedServerIds: Set<String> = emptySet(),
) {
    val connectionPhase: ProxyConnectionPhase
        get() = when (tunnelSnapshot.phase) {
            TunnelPhase.Connected -> ProxyConnectionPhase.Connected
            TunnelPhase.Connecting, TunnelPhase.Disconnecting -> ProxyConnectionPhase.Connecting
            TunnelPhase.Disconnected, TunnelPhase.Failed -> ProxyConnectionPhase.Disconnected
        }

    val isRunning: Boolean get() = tunnelSnapshot.phase == TunnelPhase.Connected
    val isConnecting: Boolean get() = connectionPhase == ProxyConnectionPhase.Connecting
}

/** A single user intent from the Home surface. */
sealed interface ProxyHomeAction {
    data class SelectGroup(val groupId: String) : ProxyHomeAction
    data class SetSearchQuery(val query: String) : ProxyHomeAction
    data class SetSearchVisible(val visible: Boolean) : ProxyHomeAction
    data class ToggleSubscriptionExpanded(val groupId: String) : ProxyHomeAction
    data class ToggleSection(val groupId: String, val sectionId: String) : ProxyHomeAction
    /** Keeps the user's changes to one group's sections. */
    data class SetSectionEdits(val groupId: String, val edits: SubscriptionSectionEdits) : ProxyHomeAction
    data object DismissMessage : ProxyHomeAction
    data class ToggleServerMark(val serverId: String) : ProxyHomeAction
    /** Marks every server the current page shows. */
    data object MarkAllServers : ProxyHomeAction
    data object ClearServerMarks : ProxyHomeAction

    data object ToggleTunnel : ProxyHomeAction
    data class SelectServer(val serverId: String) : ProxyHomeAction
    data class TestServer(val serverId: String) : ProxyHomeAction
    /** Measures the delay of the live connection (through the running tunnel), not of a server's config. */
    data class TestConnection(val serverId: String) : ProxyHomeAction
    data class TestVisibleServers(val serverIds: List<String>) : ProxyHomeAction
    /** Compatibility intent; the store resolves it against its current filtered server list. */
    data object TestAllVisibleServers : ProxyHomeAction
    data class TestGroup(val groupId: String) : ProxyHomeAction
    data object CancelLatencyTests : ProxyHomeAction
    data class RefreshSubscription(val id: String) : ProxyHomeAction
    data object RefreshAllSubscriptions : ProxyHomeAction
    data class PingSubscription(val id: String) : ProxyHomeAction
    data class ToggleSubscriptionEnabled(val id: String) : ProxyHomeAction
    data class AddServer(val kind: ProxyHomeServerKind) : ProxyHomeAction
    data object AddSubscription : ProxyHomeAction
    data class ImportServers(val source: ProxyHomeImportSource) : ProxyHomeAction
    data class EditServer(val id: String) : ProxyHomeAction
    data class DeleteServer(val id: String) : ProxyHomeAction
    data class DeleteServers(val serverIds: List<String>) : ProxyHomeAction
    data class SetServersPinned(val serverIds: List<String>, val pinned: Boolean) : ProxyHomeAction
    data class ShowServerQr(val id: String) : ProxyHomeAction
    data class CopyServer(val id: String, val format: ProxyHomeCopyFormat) : ProxyHomeAction
    data class EditSubscription(val id: String) : ProxyHomeAction
    data class EditGroup(val groupId: String?) : ProxyHomeAction
    data class DeleteGroup(val groupId: String) : ProxyHomeAction
    data class MoveGroup(val groupId: String, val offset: Int) : ProxyHomeAction
    data class MoveServer(val serverId: String, val offset: Int) : ProxyHomeAction
    data class ReorderServer(val fromServerId: String, val toServerId: String) : ProxyHomeAction
    data class OpenStrategyMemberPicker(val serverId: String) : ProxyHomeAction
    data class SelectStrategyMember(val serverId: String, val memberId: String) : ProxyHomeAction
    data class SetSort(val mode: ProxyHomeSortMode) : ProxyHomeAction
    data class RunServerTool(val tool: ProxyHomeServerTool) : ProxyHomeAction
    data class OpenExternalLink(val url: String) : ProxyHomeAction
}

/** Platform work requested by [ProxyHomeAction]; UI and store never dispatch host callbacks twice. */
sealed interface ProxyHomeEffect {
    data object ToggleTunnel : ProxyHomeEffect
    data class SelectServer(val serverId: String) : ProxyHomeEffect
    data class TestServer(val serverId: String) : ProxyHomeEffect
    data class TestConnection(val serverId: String) : ProxyHomeEffect
    data class TestVisibleServers(val serverIds: List<String>) : ProxyHomeEffect
    data class TestGroup(val groupId: String) : ProxyHomeEffect
    data object CancelLatencyTests : ProxyHomeEffect
    data class RefreshSubscription(val id: String) : ProxyHomeEffect
    data object RefreshAllSubscriptions : ProxyHomeEffect
    data class PingSubscription(val id: String) : ProxyHomeEffect
    data class ToggleSubscriptionEnabled(val id: String) : ProxyHomeEffect
    data class AddServer(val kind: ProxyHomeServerKind) : ProxyHomeEffect
    data object AddSubscription : ProxyHomeEffect
    data class ImportServers(val source: ProxyHomeImportSource) : ProxyHomeEffect
    data class EditServer(val id: String) : ProxyHomeEffect
    data class DeleteServer(val id: String) : ProxyHomeEffect
    /** Already confirmed by the shared screen. */
    data class DeleteServers(val serverIds: List<String>) : ProxyHomeEffect
    data class SetServersPinned(val serverIds: List<String>, val pinned: Boolean) : ProxyHomeEffect
    data class SetSectionEdits(val groupId: String, val edits: SubscriptionSectionEdits) : ProxyHomeEffect
    data class ShowServerQr(val id: String) : ProxyHomeEffect
    data class CopyServer(val id: String, val format: ProxyHomeCopyFormat) : ProxyHomeEffect
    data class EditSubscription(val id: String) : ProxyHomeEffect
    data class EditGroup(val groupId: String?) : ProxyHomeEffect
    data class DeleteGroup(val groupId: String) : ProxyHomeEffect
    data class MoveGroup(val groupId: String, val offset: Int) : ProxyHomeEffect
    data class MoveServer(val serverId: String, val offset: Int) : ProxyHomeEffect
    data class ReorderServer(val fromServerId: String, val toServerId: String) : ProxyHomeEffect
    data class OpenStrategyMemberPicker(val serverId: String) : ProxyHomeEffect
    data class SelectStrategyMember(val serverId: String, val memberId: String) : ProxyHomeEffect
    data class SetSort(val mode: ProxyHomeSortMode) : ProxyHomeEffect
    data class RunServerTool(val tool: ProxyHomeServerTool) : ProxyHomeEffect
    data class OpenExternalLink(val url: String) : ProxyHomeEffect
}

fun interface ProxyHomeEffectHandler {
    suspend fun handle(effect: ProxyHomeEffect): Result<Unit>
}

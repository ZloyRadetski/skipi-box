// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.feedback.LocalTipNotifier
import app.skipi.ui.resources.desktop_home_action_failed
import app.skipi.ui.resources.proxy_server_list_latency_failed
import app.skipi.ui.resources.desktop_home_clipboard_read_failed
import app.skipi.ui.resources.desktop_home_file_read_failed
import app.skipi.ui.resources.desktop_home_group_change_failed
import app.skipi.ui.resources.desktop_home_group_delete_failed
import app.skipi.ui.resources.desktop_home_group_move_failed
import app.skipi.ui.resources.desktop_home_group_not_found
import app.skipi.ui.resources.desktop_home_group_save_failed
import app.skipi.ui.resources.desktop_home_import_error
import app.skipi.ui.resources.desktop_home_import_failed
import app.skipi.ui.resources.desktop_home_not_ready
import app.skipi.ui.resources.desktop_home_select_server
import app.skipi.ui.resources.desktop_home_subscription_prepare_failed
import app.skipi.ui.resources.desktop_home_subscription_save_failed
import app.skipi.ui.resources.desktop_status_error_markers
import features.subscription.DefaultSubscriptionUserAgent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import app.skipi.app.home.ProxyHomeTunnelIp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import app.skipi.app.home.ProxyHomeAction
import app.skipi.app.home.ProxyHomeButtonPosition
import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyServerSummary
import app.skipi.app.home.ProxyHomeEffectHandler
import app.skipi.app.home.ProxyHomeImportSource
import app.skipi.app.home.ConnectionClock
import app.skipi.app.home.ProxyHomeInput
import app.skipi.app.home.ProxyHomePresentation
import app.skipi.app.home.ProxyHomeQrPayload
import app.skipi.app.home.ProxyHomeServerKind
import app.skipi.app.home.ProxyHomeServerTool
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.proxyHomeSortModeFromAndroidValue
import app.skipi.app.home.ProxyHomeStore
import app.skipi.app.model.SubscriptionCatalog
import app.skipi.app.subscription.SubscriptionEditorSaveResult
import app.skipi.app.server.ProxyServerEditResult
import app.skipi.app.server.ProxyServerEditApplyOutcome
import app.skipi.app.server.createProxyServerEditorDraft
import app.skipi.ui.home.ProxyHomeScreen
import app.skipi.ui.home.SkipiConnectionLogPanel
import app.skipi.ui.navigation.SkipiNavigationAction
import app.skipi.ui.navigation.SkipiTool
import app.skipi.ui.home.rememberSaveableProxyHomePresentation
import app.skipi.ui.components.DeleteConfirmationDialog
import app.skipi.ui.home.dialogs.SkipiAddSourceDialog
import app.skipi.ui.home.dialogs.SkipiAddSourceMode
import app.skipi.ui.home.dialogs.SkipiImportDialog
import app.skipi.ui.subscription.SubscriptionGroupEditorDialog
import app.skipi.ui.subscription.SubscriptionGroupUiState
import app.skipi.ui.subscription.toSubscriptionGroupUiState
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_cancel
import app.skipi.ui.resources.common_delete
import app.skipi.ui.resources.common_unknown_group
import app.skipi.ui.resources.proxy_editor_strategy_group_all_groups
import app.skipi.ui.resources.proxy_editor_strategy_group_least_load
import app.skipi.ui.resources.proxy_editor_strategy_group_least_ping
import app.skipi.ui.resources.proxy_editor_strategy_group_random
import app.skipi.ui.resources.proxy_editor_strategy_group_round_robin
import app.skipi.ui.resources.proxy_editor_strategy_group_select
import app.skipi.ui.resources.proxy_server_list_chain_proxy_summary
import app.skipi.ui.resources.proxy_server_list_strategy_group_summary
import app.skipi.ui.resources.proxy_server_list_strategy_group_summary_with_filter
import app.skipi.ui.resources.proxy_server_qr_generate_failed
import app.skipi.ui.resources.proxy_server_list_strategy_group_no_members
import app.skipi.ui.resources.proxy_server_list_delete_all
import app.skipi.ui.resources.proxy_server_list_delete_duplicates
import app.skipi.ui.resources.proxy_server_list_delete_invalid
import app.skipi.ui.resources.subscription_delete
import app.skipi.ui.resources.subscription_default_group
import app.skipi.ui.resources.subscription_invalid_url
import app.skipi.ui.resources.proxy_group_select_active_server
import app.skipi.ui.resources.proxy_editor_strategy_group_no_servers
import app.skipi.ui.resources.proxy_server_list_auto_balancers
import app.skipi.ui.resources.routing_default_proxy_server
import app.skipi.ui.server.editor.GroupMemberChoice
import app.skipi.ui.server.editor.ProxyServerEditorMemberOption
import app.skipi.ui.server.editor.SkipiSelectGroupMemberDialog
import app.skipi.app.proxy.ProxyServerRow
import app.skipi.app.proxy.resolveStrategyGroupMembers
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.Custom
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.canBeUsedInGeneratedProxyPlan
import features.proxy.server.model.isCompositeProxyServer
import features.proxy.server.model.extractLeadingCountryFlagOrNull
import features.proxy.server.model.stripLeadingCountryFlag
import features.subscription.DefaultSubscriptionExpiryReminders
import features.proxy.server.presentation.ProxyServerPresentationFormatter
import features.proxy.server.presentation.ProxyServerPresentationLabels
import features.proxy.server.presentation.ProxyServerPresentationNode
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import platform.TunnelPhase
import platform.TunnelSnapshot
import utils.runCatchingCancellable

/**
 * Desktop adaptation of ProxyServerListPage using the shared adaptive ProxyHomeScreenContent.
 */
@Composable
internal fun DesktopProxyHome(
    serverLibrary: DesktopServerLibrary,
    subscriptionLibrary: DesktopSubscriptionLibrary,
    subscriptionCatalog: SubscriptionCatalog,
    subscriptionUpdate: DesktopSubscriptionUpdate?,
    serverLink: String,
    subscriptionUrl: String,
    updatingSubscription: Boolean,
    refreshingSubscriptionIds: Set<Int> = emptySet(),
    running: Boolean,
    connecting: Boolean = false,
    /** The group Home showed last, kept across restarts. Null keeps nothing. */
    lastGroupStore: DesktopLastGroupStore? = null,
    /** False while the servers are still being decoded; [serverLibrary] then holds none yet. */
    listsLoaded: Boolean = true,
    /** Process-wide, so the session time survives leaving and returning to Home. */
    connectionClock: ConnectionClock = ConnectionClock(),
    /** Null while the Home log is switched off. */
    connectionLog: DesktopConnectionLog? = null,
    tunnelIp: ProxyHomeTunnelIp? = null,
    runtimeOutboundMetric: String? = null,
    canToggleTunnel: Boolean,
    tunnelMessage: String,
    serverMessage: String,
    subscriptionMessage: String,
    confirmDeletion: Boolean,
    activeProfileName: String?,
    activeTrafficConfigId: Int?,
    trafficConfigContentById: Map<Int, String> = emptyMap(),
    exportFullJson: suspend (ProxyServerEditResult) -> String,
    onSelectStrategyMember: (Int, Int) -> Unit,
    latencyByServerId: Map<Int, DesktopServerLatencyResult>,
    testingServerIds: Set<Int>,
    /** Servers whose live connection is being measured; shown as testing without becoming a bulk test. */
    connectionTestingServerIds: Set<Int> = emptySet(),
    pingingSubscriptionIds: Set<Int>,
    onServerLinkChange: (String) -> Unit,
    onSubscriptionUrlChange: (String) -> Unit,
    onToggleTunnel: () -> Unit,
    onSelectServer: (Int) -> Unit,
    onDeleteServer: (Int) -> Unit,
    onSaveServer: (ProxyServerEditResult, (ProxyServerEditApplyOutcome) -> Unit) -> Unit,
    onMeasureServers: (List<Pair<Int, ProxyServer<*>>>) -> Unit,
    onLaunchHomeLatencyTest: (List<Pair<Int, ProxyServer<*>>>, () -> Unit) -> Job,
    onPingSubscriptionServers: (Int, List<Pair<Int, ProxyServer<*>>>) -> Unit = { _, targets -> onMeasureServers(targets) },
    onUpdateSubscriptionById: (Int) -> Unit,
    onRefreshAllSubscriptions: (() -> Unit)? = null,
    onDeleteDuplicateServers: ((Set<Int>) -> Unit)? = null,
    onDeleteInvalidServers: ((Set<Int>) -> Unit)? = null,
    onRestartService: (() -> Unit)? = null,
    onResetTunnel: (() -> Unit)? = null,
    onDeleteAllServers: ((Set<Int>) -> Unit)? = null,
    onDeleteServers: ((Set<Int>) -> Unit)? = null,
    onSetServersPinned: ((Set<Int>, Boolean) -> Unit)? = null,
    onSetSectionEdits: ((Int, features.subscription.SubscriptionSectionEdits) -> Unit)? = null,
    onCancelLatencyTests: (() -> Unit)? = null,
    activeMember: String? = null,
    onTestConnection: ((Int) -> Unit)? = null,
    onPrepareSubscription: suspend (DesktopSubscriptionInstallUri) -> Result<String>,
    onImport: suspend (DesktopProxyImportInput) -> Result<String>,
    updateBanner: (@Composable () -> Unit)? = null,
    onSaveSubscriptionGroup: suspend (SubscriptionGroupUiState, Boolean, Boolean) -> SubscriptionEditorSaveResult,
    onSetSubscriptionEnabled: suspend (Int, Boolean) -> Unit,
    onDeleteSubscription: suspend (Int) -> Unit,
    contentPadding: PaddingValues,
    desktopSettings: DesktopAppSettings = DesktopAppSettings(),
    onMoveGroup: suspend (Int, Int) -> Unit,
    onMoveServer: (fromServerId: Int, toServerId: Int) -> Result<Unit> = { _, _ -> Result.success(Unit) },
    onHomeSortModeChange: (ProxyHomeSortMode) -> Unit = {},
    onHomeLeftColumnExtraChange: (Float) -> Unit = {},
    onHomeFloatingButtonMoved: (ProxyHomeButtonPosition) -> Unit = {},
    /** Tools listed as a menu in the Home header; the sidebar lists them itself, so it passes none. */
    pinnedTools: List<SkipiTool> = emptyList(),
    onOpenPinnedTool: (SkipiTool) -> Unit = {},
    extraPinnedActions: List<SkipiNavigationAction> = emptyList(),
    /** Receives the servers and groups shown, for the site checker to name and search them. */
    onCatalog: (DesktopCheckerCatalog) -> Unit = {},
) {
    var addDialogVisible by remember { mutableStateOf(false) }
    var importDialogVisible by remember { mutableStateOf(false) }
    var addMode by remember { mutableStateOf(SkipiAddSourceMode.Server) }
    var localMessage by remember { mutableStateOf("") }
    val tips = LocalTipNotifier.current
    val reportFailure: (String) -> Unit = { message ->
        localMessage = message
        tips.show(message)
    }
    var pendingServerDeletion by remember { mutableStateOf<Int?>(null) }
    var pendingSubscriptionDeletion by remember { mutableStateOf<Int?>(null) }
    var pendingToolDeletion by remember { mutableStateOf<ProxyHomeServerTool?>(null) }
    var qrPayload by remember { mutableStateOf<ProxyHomeQrPayload?>(null) }
    var editingServerId by remember { mutableStateOf<Int?>(null) }
    var subscriptionEditorVisible by remember { mutableStateOf(false) }
    var editingSubscriptionGroup by remember { mutableStateOf<SubscriptionGroupUiState?>(null) }
    var editingManualGroup by remember { mutableStateOf(false) }
    var editingServerModel by remember { mutableStateOf<ProxyServerEditResult?>(null) }
    var selectingMembersForServerId by remember { mutableStateOf<Int?>(null) }

    val decodedServers = remember(serverLibrary) {
        serverLibrary.servers.map { stored -> stored to stored.decode().getOrNull() }
    }
    val groupCatalog = remember(serverLibrary, subscriptionLibrary, activeTrafficConfigId, desktopSettings.enableAllProxyGroup) {
        DesktopProxyGroups.create(
            serverLibrary,
            subscriptionLibrary,
            DesktopProxyGroupOptions(
                activeTrafficConfigId = activeTrafficConfigId,
                enableAllProxyGroup = desktopSettings.enableAllProxyGroup,
            ),
        )
    }
    val combinedStatusMessage = listOf(tunnelMessage, subscriptionMessage, serverMessage, localMessage)
        .firstOrNull { it.isNotBlank() }
    val errorMarkers = stringResource(Res.string.desktop_status_error_markers)
    val isStatusError = combinedStatusMessage?.let { msg ->
        desktopStatusMessageIsError(msg, errorMarkers)
    } ?: false

    val selectedServer = decodedServers.firstOrNull { (stored, _) -> stored.id == serverLibrary.selectedServerId }?.second
    val selectedTitle = selectedServer?.getInfo()?.remarks.orEmpty().ifBlank { stringResource(Res.string.desktop_home_select_server) }
    var sortMode by remember(desktopSettings.proxyServerListSort) {
        mutableStateOf(proxyHomeSortModeFromAndroidValue(desktopSettings.proxyServerListSort))
    }

    val unknownGroupName = stringResource(Res.string.common_unknown_group)
    val defaultGroupName = stringResource(Res.string.subscription_default_group)
    val allGroupsLabel = stringResource(Res.string.proxy_editor_strategy_group_all_groups)
    val autoBalancerName = stringResource(Res.string.proxy_server_list_auto_balancers)
    val defaultProxyServerTemplate = stringResource(Res.string.routing_default_proxy_server)
    val subscriptionSummaries = subscriptionCatalog.subscriptions.associate { subscription ->
        val group = subscription.toSubscriptionGroupUiState(defaultGroupName)
        group.id to group.toServerPickerSubscriptionSummary()
    }
    val invalidSubscriptionUrlMessage = stringResource(Res.string.subscription_invalid_url)
    val presentationLabels = ProxyServerPresentationLabels(
        unknownGroupName = unknownGroupName,
        allGroupsName = allGroupsLabel,
        selectName = stringResource(Res.string.proxy_editor_strategy_group_select),
        leastPingName = stringResource(Res.string.proxy_editor_strategy_group_least_ping),
        leastLoadName = stringResource(Res.string.proxy_editor_strategy_group_least_load),
        randomName = stringResource(Res.string.proxy_editor_strategy_group_random),
        roundRobinName = stringResource(Res.string.proxy_editor_strategy_group_round_robin),
        strategyGroupSummaryTemplate = stringResource(Res.string.proxy_server_list_strategy_group_summary),
        strategyGroupSummaryWithFilterTemplate = stringResource(Res.string.proxy_server_list_strategy_group_summary_with_filter),
        chainProxySummaryTemplate = stringResource(Res.string.proxy_server_list_chain_proxy_summary),
    )
    val presentationGroupNames = remember(subscriptionLibrary.subscriptions, unknownGroupName) {
        subscriptionLibrary.subscriptions.associate { subscription ->
            subscription.id to subscription.name.ifBlank { unknownGroupName }
        }
    }
    val presentationFormatter = remember(presentationGroupNames, presentationLabels) {
        ProxyServerPresentationFormatter(presentationGroupNames, presentationLabels)
    }
    val presentationNodes = remember(decodedServers) {
        decodedServers.mapNotNull { (stored, server) ->
            server?.let { current ->
                ProxyServerPresentationNode(
                    id = stored.id,
                    groupId = stored.subscriptionId,
                    server = current,
                )
            }
        }
    }
    val editorProxyServers = remember(decodedServers) {
        decodedServers.mapNotNull { (stored, server) ->
            server?.let { current ->
                ProxyServerRow(
                    id = stored.id,
                    groupId = stored.subscriptionId ?: DesktopProxyGroupIds.DefaultManualSubscriptionId,
                    server = current,
                )
            }
        }
    }
    val editorInputs = remember(
        editorProxyServers,
        subscriptionCatalog,
        subscriptionSummaries,
        editingServerModel?.serverId,
        allGroupsLabel,
        defaultGroupName,
        autoBalancerName,
        defaultProxyServerTemplate,
    ) {
        projectDesktopProxyServerEditorInputs(
            proxyServers = editorProxyServers,
            subscriptionCatalog = subscriptionCatalog,
            subscriptionSummaries = subscriptionSummaries,
            allGroupsLabel = allGroupsLabel,
            defaultGroupName = defaultGroupName,
            autoBalancerName = autoBalancerName,
            defaultProxyServerTemplate = defaultProxyServerTemplate,
            excludedServerId = editingServerModel?.serverId,
        )
    }

    val groupWithoutMembersText = stringResource(Res.string.proxy_server_list_strategy_group_no_members)
    // The library's projection is made once per library change; latencies and running tests are laid over it, so a
    // bulk ping's batches (every ~150 ms) touch only the rows they changed.
    val baseProjection = remember(
        groupCatalog,
        decodedServers,
        subscriptionLibrary,
        serverLibrary.selectedServerId,
        presentationFormatter,
        presentationNodes,
        refreshingSubscriptionIds,
        pingingSubscriptionIds,
        groupWithoutMembersText,
    ) {
        projectDesktopProxyHomeProjection(
            groupCatalog = groupCatalog,
            decodedServers = decodedServers,
            subscriptionLibrary = subscriptionLibrary,
            selectedServerId = serverLibrary.selectedServerId,
            latencyByServerId = emptyMap(),
            testingServerIds = emptySet(),
            presentationFormatter = presentationFormatter,
            presentationNodes = presentationNodes,
            refreshingSubscriptionIds = refreshingSubscriptionIds,
            pingingSubscriptionIds = pingingSubscriptionIds,
            groupWithoutMembersText = groupWithoutMembersText,
        )
    }
    val serverById = remember(decodedServers) {
        decodedServers.mapNotNull { (stored, server) -> server?.let { stored.id to it } }.toMap()
    }
    val previousOverlay = remember { arrayOfNulls<List<ProxyServerSummary>>(1) }
    val overlaidServers = remember(baseProjection, serverById, latencyByServerId, testingServerIds, connectionTestingServerIds) {
        overlayDesktopProxyHomeLatency(
            servers = baseProjection.servers,
            serverById = serverById,
            latencyByServerId = latencyByServerId,
            testingServerIds = testingServerIds + connectionTestingServerIds,
            groupWithoutMembersText = groupWithoutMembersText,
            previous = previousOverlay[0],
        ).also { previousOverlay[0] = it }
    }
    LaunchedEffect(baseProjection) { onCatalog(DesktopCheckerCatalog(baseProjection.groups, baseProjection.servers)) }
    val proxyGroups = baseProjection.groups
    val allProxyServers = overlaidServers

    val desktopCapabilities = desktopProxyHomeActionCapabilities(
        subscriptions = subscriptionLibrary.subscriptions,
        onRefreshAllSubscriptions = onRefreshAllSubscriptions,
        onDeleteDuplicateServers = onDeleteDuplicateServers,
        onDeleteInvalidServers = onDeleteInvalidServers,
        onRestartService = onRestartService,
        onResetTunnel = onResetTunnel,
        onDeleteAllServers = onDeleteAllServers,
        onSetSectionEdits = onSetSectionEdits,
    )
    val availableActions = desktopProxyHomeAvailableActions(
        capabilityActions = desktopCapabilities.actions,
        servers = allProxyServers,
        hasStrategyGroup = decodedServers.any { (_, server) -> server is StrategyGroup },
        subscriptions = subscriptionLibrary.subscriptions,
        groupCatalog = groupCatalog,
        canToggleTunnel = canToggleTunnel,
        hasCancelableLatencyTests = testingServerIds.isNotEmpty() && onCancelLatencyTests != null,
        canTestConnection = running && onTestConnection != null,
        pingingSubscriptionIds = pingingSubscriptionIds,
        updatingSubscription = updatingSubscription,
        sortMode = sortMode,
    )

    val homeInput = ProxyHomeInput(
        tunnelSnapshot = desktopProxyHomeTunnelSnapshot(running = running, connecting = connecting),
        connectedSince = connectionClock.update(running),
        selectedServerId = serverLibrary.selectedServerId?.toString(),
        // As on Android: the balancer, and the server it is using.
        selectedServerTitle = if (running && activeMember != null) "$selectedTitle \u2014 $activeMember" else selectedTitle,
        activeProfileName = activeProfileName,
        canToggleTunnel = canToggleTunnel,
        tunnelBusy = connecting,
        groups = proxyGroups,
        servers = allProxyServers,
        isTestingLatency = testingServerIds.isNotEmpty(),
        tunnelIp = tunnelIp,
        runtimeOutboundMetric = runtimeOutboundMetric,
        statusMessage = combinedStatusMessage,
        isStatusError = isStatusError,
        sortMode = sortMode,
        searchEnabled = desktopSettings.showServerSearch,
        // Swiping between subscriptions is a touch gesture: a value saved or restored earlier must not act on a desktop.
        subscriptionSwipeEnabled = false,
        displayOptions = desktopSettings.toProxyHomeDisplayOptions(),
        availableActions = availableActions,
        availableImportSources = setOf(
            ProxyHomeImportSource.ManualInput,
            ProxyHomeImportSource.Clipboard,
            ProxyHomeImportSource.File,
        ),
        availableCopyFormats = buildSet {
            add(ProxyHomeCopyFormat.FullJson)
            if (allProxyServers.any { server -> ProxyHomeCopyFormat.QrCode in server.availableCopyFormats }) {
                add(ProxyHomeCopyFormat.Url)
                add(ProxyHomeCopyFormat.QrCode)
            }
        },
        availableServerKinds = ProxyHomeServerKind.entries.toSet(),
        availableServerTools = desktopCapabilities.serverTools,
    )

    val scope = rememberCoroutineScope()
    val initialSelectedGroupId = remember { initialDesktopProxyHomeGroupId(serverLibrary) }
    var homePresentation by rememberSaveableProxyHomePresentation(
        ProxyHomePresentation(selectedGroupId = initialSelectedGroupId),
    )
    val effectContextState = remember { mutableStateOf<DesktopProxyHomeEffectContext?>(null) }
    val homeStore = remember {
        // One at a time, so of two quick switches the later one is what stays in the file.
        val lastGroupWrites = Dispatchers.IO.limitedParallelism(1)
        ProxyHomeStore(
            initialInput = homeInput,
            initialPresentation = homePresentation,
            scope = scope,
            effectHandler = ProxyHomeEffectHandler { effect ->
                effectContextState.value?.handle(effect)
                    ?: Result.failure(IllegalStateException(desktopText(Res.string.desktop_home_not_ready)))
            },
            lastGroupId = lastGroupStore?.load(),
            onGroupSelected = { groupId -> scope.launch(lastGroupWrites) { lastGroupStore?.save(groupId) } },
        )
    }
    LaunchedEffect(homeInput) {
        homeStore.updateInput(homeInput)
    }
    val homeUiState by homeStore.uiState.collectAsState()
    var pendingSavedHomeGroupId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(homeUiState.groups, pendingSavedHomeGroupId) {
        val resolution = resolvePendingDesktopProxyHomeGroupSelection(
            pendingGroupId = pendingSavedHomeGroupId,
            availableGroupIds = homeUiState.groups.mapTo(linkedSetOf()) { group -> group.id },
        )
        resolution.groupToSelect?.let { groupId ->
            homeStore.dispatch(ProxyHomeAction.SelectGroup(groupId))
        }
        pendingSavedHomeGroupId = resolution.pendingGroupId
    }
    LaunchedEffect(homeStore, homeUiState.selectedGroupId, homeUiState.searchQuery, homeUiState.isSearchVisible, homeUiState.pages) {
        val nextPresentation = ProxyHomePresentation(
            selectedGroupId = homeUiState.selectedGroupId,
            searchQuery = homeUiState.searchQuery,
            isSearchVisible = homeUiState.isSearchVisible,
            collapsedSubscriptionGroupIds = homeUiState.pages
                .filterNot { page -> page.subscriptionExpanded }
                .mapTo(linkedSetOf()) { page -> page.group.id },
        )
        if (homePresentation != nextPresentation) homePresentation = nextPresentation
    }
    val importFromClipboard: () -> Unit = {
        scope.launch {
            readDesktopClipboardText().onSuccess { text ->
                val install = text.trim().toDesktopSubscriptionInstallClipboardUriOrNull()
                if (install != null) {
                    onPrepareSubscription(install).fold(
                        onSuccess = { message -> localMessage = message },
                        onFailure = { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_subscription_save_failed)) },
                    )
                } else {
                    onImport(DesktopProxyImportInput.Clipboard(text)).fold(
                        onSuccess = { summary -> localMessage = summary },
                        onFailure = { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_import_failed)) },
                    )
                }
            }.onFailure { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_clipboard_read_failed)) }
        }
    }
    val importFromFile: () -> Unit = {
        scope.launch {
            chooseDesktopImportFile().onSuccess { file ->
                if (file != null) {
                    onImport(DesktopProxyImportInput.File(file.name, file.content)).fold(
                        onSuccess = { summary -> localMessage = summary },
                        onFailure = { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_import_failed)) },
                    )
                }
            }.onFailure { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_file_read_failed)) }
        }
    }

    val currentDecodedServers by rememberUpdatedState(decodedServers)
    val currentGroupCatalog by rememberUpdatedState(groupCatalog)
    val currentTestingServerIds by rememberUpdatedState(testingServerIds)
    val currentPingingSubscriptionIds by rememberUpdatedState(pingingSubscriptionIds)
    val currentHomeLatencyLauncher by rememberUpdatedState(onLaunchHomeLatencyTest)
    val currentLatencyCancel by rememberUpdatedState(onCancelLatencyTests)
    val homeLatencyCoordinator = remember {
        DesktopProxyHomeLatencyCoordinator(
            getAllTargets = {
                currentDecodedServers.mapNotNull { (stored, server) ->
                    server
                        ?.takeIf { it.canBePingedOnDesktop() }
                        ?.let { stored.id to it }
                }
            },
            targetId = { target -> target.first.toString() },
            getGroupMemberIds = { groupId ->
                currentGroupCatalog.group(groupId)?.serverIds?.mapTo(linkedSetOf()) { it.toString() }
            },
            isHostBusy = {
                currentTestingServerIds.isNotEmpty() || currentPingingSubscriptionIds.isNotEmpty()
            },
            launchTest = { targets, onFinished -> currentHomeLatencyLauncher(targets, onFinished) },
            onCancel = { currentLatencyCancel?.invoke() },
        )
    }

    val effectContext = DesktopProxyHomeEffectContext(
        decodedServers = decodedServers,
        groupCatalog = groupCatalog,
        subscriptions = subscriptionLibrary.subscriptions,
        currentGroupServerIds = groupCatalog.select(homeUiState.selectedGroupId).serverIds.toSet(),
        orderedVisibleServerIds = homeUiState.servers.mapNotNull { server -> server.id.toIntOrNull() },
        selectedServerId = serverLibrary.selectedServerId,
        pingingSubscriptionIds = pingingSubscriptionIds,
        updatingSubscription = updatingSubscription,
        confirmDeletion = confirmDeletion,
        onToggleTunnel = onToggleTunnel,
        onSelectServer = onSelectServer,
        onDeleteServer = onDeleteServer,
        onMeasureServers = onMeasureServers,
        onTestServer = homeLatencyCoordinator::testServer,
        onTestVisibleServers = homeLatencyCoordinator::testVisibleServers,
        onTestGroup = homeLatencyCoordinator::testGroup,
        onPingSubscription = onPingSubscriptionServers,
        onUpdateSubscriptionById = onUpdateSubscriptionById,
        onRefreshAllSubscriptions = onRefreshAllSubscriptions,
        onDeleteDuplicateServers = onDeleteDuplicateServers,
        onDeleteInvalidServers = onDeleteInvalidServers,
        onRestartService = onRestartService,
        onResetTunnel = onResetTunnel,
        onDeleteAllServers = onDeleteAllServers,
        onDeleteServers = onDeleteServers,
        onSetServersPinned = onSetServersPinned,
        pinnedServerIds = serverLibrary.pinnedServerIds,
        onSetSectionEdits = onSetSectionEdits,
        onCancelLatencyTests = { homeLatencyCoordinator.cancel() },
        onTestConnection = onTestConnection,
        onConfirmToolDeletion = { tool -> pendingToolDeletion = tool },
        onSetSubscriptionEnabled = { id, enabled ->
            scope.launch {
                runCatchingCancellable { onSetSubscriptionEnabled(id, enabled) }
                    .onFailure { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_group_change_failed)) }
            }
            Result.success(Unit)
        },
        onOpenAdd = { mode ->
            editingServerId = null
            if (mode == SkipiAddSourceMode.Server) onServerLinkChange("") else onSubscriptionUrlChange("")
            addMode = mode
            addDialogVisible = true
        },
        onCreateServerDraft = { kind ->
            localMessage = ""
            editingServerModel = createProxyServerEditorDraft(
                kind = kind,
                defaultGroupId = DesktopProxyGroupIds.DefaultManualSubscriptionId,
            )
        },
        onOpenImportDialog = { importDialogVisible = true },
        onImportFromClipboard = importFromClipboard,
        onImportFromFile = importFromFile,
        onEditServer = { id ->
            decodedServers.firstOrNull { it.first.id == id }?.let { (stored, server) ->
                if (server != null) {
                    localMessage = ""
                    editingServerModel = ProxyServerEditResult(
                        serverId = stored.id,
                        server = server,
                        groupId = stored.subscriptionId ?: DesktopProxyGroupIds.DefaultManualSubscriptionId,
                        returnGroupId = desktopProxyServerGroupIdForHomeGroup(homeUiState.selectedGroupId),
                    )
                }
            }
        },
        onOpenStrategyMemberPicker = { id -> selectingMembersForServerId = id },
        onSelectStrategyMember = onSelectStrategyMember,
        onDeleteServerConfirm = { id -> pendingServerDeletion = id },
        onEditSubscription = { subscription ->
            val record = subscriptionCatalog.subscriptions.firstOrNull { it.id == subscription.id }
            if (record == null) {
                reportFailure(desktopText(Res.string.desktop_home_group_not_found))
            } else {
                editingSubscriptionGroup = record.toSubscriptionGroupUiState(defaultGroupName)
                editingManualGroup = record.url.isBlank()
                subscriptionEditorVisible = true
            }
        },
        onSetSortMode = {
            sortMode = it
            onHomeSortModeChange(it)
        },
        onSetLocalMessage = { localMessage = it },
        sortMode = sortMode,
        onOpenEditGroup = { groupId ->
            if (groupId == null) {
                editingSubscriptionGroup = null
                editingManualGroup = true
                subscriptionEditorVisible = true
            } else {
                val subId = groupId.removePrefix("subscription:").toIntOrNull()
                val record = subId?.let { id -> subscriptionCatalog.subscriptions.firstOrNull { it.id == id } }
                if (record != null) {
                    editingSubscriptionGroup = record.toSubscriptionGroupUiState(defaultGroupName)
                    editingManualGroup = record.builtIn || record.url.isBlank()
                    subscriptionEditorVisible = true
                } else {
                    reportFailure(desktopText(Res.string.desktop_home_group_not_found))
                }
            }
        },
        onDeleteSubscriptionConfirm = { id -> pendingSubscriptionDeletion = id },
        onDeleteSubscription = { id ->
            requestDesktopProxyHomeSubscriptionDeletion(
                subscriptionId = id,
                selectedGroupId = homeUiState.selectedGroupId,
                requestDelete = {
                    scope.launch {
                        runCatchingCancellable { onDeleteSubscription(id) }
                            .onFailure { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_group_delete_failed)) }
                    }
                },
                selectGroup = { groupId -> homeStore.dispatch(ProxyHomeAction.SelectGroup(groupId)) },
            )
        },
        onMoveGroup = { id, offset ->
            scope.launch {
                runCatchingCancellable { onMoveGroup(id, offset) }
                    .onFailure { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_group_move_failed)) }
            }
            Result.success(Unit)
        },
        onMoveServer = onMoveServer,
        onShowServerQr = { payload ->
            qrPayload = payload
            Result.success(Unit)
        },
    )
    SideEffect {
        effectContextState.value = effectContext
    }

    if (editingServerModel == null) {
        Column(androidx.compose.ui.Modifier.fillMaxSize()) {
            updateBanner?.invoke()
            ProxyHomeScreen(
                store = homeStore,
                modifier = androidx.compose.ui.Modifier.weight(1f),
                contentPadding = contentPadding,
                // The floating bar overlays the list (as on Android) instead of cutting it off.
                floatingNavigationBottomInset = contentPadding.calculateBottomPadding(),
                topContentPadding = DesktopProxyHomeTopContentPadding,
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                leftColumnExtra = androidx.compose.ui.unit.Dp(desktopSettings.homeLeftColumnExtraDp),
                onLeftColumnExtraChange = { extra -> onHomeLeftColumnExtraChange(extra.value) },
                onFloatingButtonPositionChange = onHomeFloatingButtonMoved,
                pinnedTools = pinnedTools,
                onOpenPinnedTool = onOpenPinnedTool,
                extraPinnedActions = extraPinnedActions,
                listsLoaded = listsLoaded,
                wideSidePanel = connectionLog?.let { log ->
                    { panelModifier ->
                        val logState by log.state.collectAsState()
                        SkipiConnectionLogPanel(
                            state = logState,
                            connected = running,
                            formatTime = ::formatDesktopConnectionLogTime,
                            onHeldChange = log::setHeld,
                            onCopy = { host -> copyToClipboard(host) },
                            modifier = panelModifier,
                        )
                    }
                },
            )
        }
    }

    qrPayload?.let { payload ->
        DesktopProxyServerQrCodeDialog(
            title = payload.title,
            text = payload.text,
            generationFailedMessage = stringResource(Res.string.proxy_server_qr_generate_failed),
            onDismissRequest = { qrPayload = null },
        )
    }

    selectingMembersForServerId?.let { serverId ->
        val strategyGroup = decodedServers.firstOrNull { it.first.id == serverId }?.second as? StrategyGroup
        if (strategyGroup == null) {
            selectingMembersForServerId = null
        } else {
            val latencyFailed = stringResource(Res.string.proxy_server_list_latency_failed)
            val choices = remember(strategyGroup, decodedServers, trafficConfigContentById, latencyByServerId, latencyFailed) {
                val records = decodedServers.mapNotNull { (stored, server) ->
                    server?.let {
                        ProxyServerRow(
                            id = stored.id,
                            groupId = stored.subscriptionId ?: DesktopProxyGroupIds.DefaultManualSubscriptionId,
                            server = it,
                        )
                    }
                }
                val resolved = resolveStrategyGroupMembers(
                    strategyGroup = strategyGroup,
                    servers = records,
                    trafficConfigContentById = trafficConfigContentById,
                    stripLeadingFlag = { value -> value.stripLeadingCountryFlag() },
                )
                val selectedId = strategyGroup.selectedMemberId ?: resolved.firstOrNull()?.id
                resolved.map { record ->
                    val info = record.server.getInfo()
                    val flag = info.remarks.extractLeadingCountryFlagOrNull()
                    val name = info.remarks.stripLeadingCountryFlag().ifBlank { info.protocol }
                    val latency = when (val result = latencyByServerId[record.id]) {
                        is DesktopServerLatencyResult.Success -> "${result.milliseconds} ms"
                        DesktopServerLatencyResult.Timeout, is DesktopServerLatencyResult.Error -> latencyFailed
                        null -> ""
                    }
                    GroupMemberChoice(
                        id = record.id,
                        displayName = name,
                        protocol = info.protocol,
                        flag = flag,
                        latency = latency,
                        selected = record.id == selectedId,
                    )
                }
            }
            SkipiSelectGroupMemberDialog(
                show = true,
                title = strategyGroup.remarks.ifBlank { stringResource(Res.string.proxy_group_select_active_server) },
                summary = stringResource(Res.string.proxy_group_select_active_server),
                members = choices,
                noMembersMessage = stringResource(Res.string.proxy_editor_strategy_group_no_servers),
                cancelLabel = stringResource(Res.string.common_cancel),
                onDismissRequest = { selectingMembersForServerId = null },
                onSelectMember = { memberId ->
                    onSelectStrategyMember(serverId, memberId)
                    selectingMembersForServerId = null
                },
            )
        }
    }

    if (addDialogVisible) {
        SkipiAddSourceDialog(
            show = addDialogVisible,
            mode = addMode,
            serverLink = serverLink,
            subscriptionUrl = subscriptionUrl,
            isEditingServer = editingServerId != null,
            isSubmitting = updatingSubscription,
            onModeChange = { mode ->
                if (mode != SkipiAddSourceMode.Server) editingServerId = null
                addMode = mode
            },
            onServerLinkChange = onServerLinkChange,
            onSubscriptionUrlChange = onSubscriptionUrlChange,
            onSaveServer = { server ->
                onSaveServer(
                    ProxyServerEditResult(
                        serverId = editingServerId,
                        server = server,
                        groupId = DesktopProxyGroupIds.DefaultManualSubscriptionId,
                    ),
                ) {}
                editingServerId = null
                addDialogVisible = false
            },
            onSaveSubscription = { url ->
                val uri = DesktopSubscriptionInstallUri.parseOrNull(url)
                if (uri != null) {
                    scope.launch {
                        onPrepareSubscription(uri).fold(
                            onSuccess = { message ->
                                localMessage = message
                                addDialogVisible = false
                            },
                            onFailure = { error ->
                                reportFailure(error.message ?: desktopText(Res.string.desktop_home_subscription_prepare_failed))
                            },
                        )
                    }
                }
            },
            onClipboardImport = importFromClipboard,
            onFileImport = importFromFile,
            onDismiss = { addDialogVisible = false },
        )
    }

    var importText by remember { mutableStateOf("") }
    if (importDialogVisible) {
        SkipiImportDialog(
            show = importDialogVisible,
            importText = importText,
            replaceExisting = false,
            showReplaceConfiguration = false,
            onImportTextChange = { importText = it },
            onReplaceExistingChange = {},
            onClipboardImport = importFromClipboard,
            onFileImport = importFromFile,
            onConfirmImport = {
                val input = DesktopProxyImportInput.Text(importText)
                scope.launch {
                    onImport(input).fold(
                        onSuccess = { summary ->
                            localMessage = summary
                            importDialogVisible = false
                            importText = ""
                        },
                        onFailure = { error ->
                            reportFailure(error.message ?: desktopText(Res.string.desktop_home_import_error))
                        },
                    )
                }
            },
            onDismiss = { importDialogVisible = false },
        )
    }

    editingServerModel?.let { editResult ->
        val memberOptions = remember(decodedServers, presentationNodes, presentationFormatter, editResult.serverId, unknownGroupName) {
            decodedServers.mapNotNull { (stored, candidate) ->
                val member = candidate ?: return@mapNotNull null
                if (stored.id == editResult.serverId || member.isCompositeProxyServer() || member is Custom && !member.canBeUsedInGeneratedProxyPlan()) {
                    return@mapNotNull null
                }
                val node = presentationNodes.firstOrNull { it.id == stored.id }
                ProxyServerEditorMemberOption(
                    id = stored.id,
                    label = node?.let { presentationFormatter.displayOf(it, presentationNodes).summary }
                        ?: member.getInfo().remarks.ifBlank { unknownGroupName },
                )
            }
        }
        DesktopProxyServerEditorHost(
            contentPadding = contentPadding,
            editResult = editResult,
            groupOptions = editorInputs.groupOptions,
            memberOptions = memberOptions,
            memberGroups = editorInputs.memberGroups,
            confirmDeletion = confirmDeletion,
            onSave = { result ->
                onSaveServer(result) { outcome ->
                    outcome.toDesktopProxyHomeGroupId()?.let { groupId ->
                        pendingSavedHomeGroupId = groupId
                    }
                }
            },
            onDismiss = {
                editingServerModel = null
                localMessage = ""
            },
            onMessage = { localMessage = it },
            // Home itself no longer shows notices, so the editor shows its own (copied, invalid JSON, clipboard errors).
            statusMessage = localMessage.takeIf(String::isNotBlank),
            exportFullJson = exportFullJson,
        )
    }

    pendingServerDeletion?.let { serverId ->
        DeleteConfirmationDialog(
            show = true,
            title = stringResource(Res.string.common_delete),
            onDismissRequest = { pendingServerDeletion = null },
            onConfirm = {
                onDeleteServer(serverId)
                pendingServerDeletion = null
            },
        )
    }

    pendingSubscriptionDeletion?.let { subscriptionId ->
        DeleteConfirmationDialog(
            show = true,
            title = stringResource(Res.string.subscription_delete),
            onDismissRequest = { pendingSubscriptionDeletion = null },
            onConfirm = {
                pendingSubscriptionDeletion = null
                requestDesktopProxyHomeSubscriptionDeletion(
                    subscriptionId = subscriptionId,
                    selectedGroupId = homeUiState.selectedGroupId,
                    requestDelete = {
                        scope.launch {
                            runCatchingCancellable { onDeleteSubscription(subscriptionId) }
                                .onFailure { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_group_delete_failed)) }
                        }
                    },
                    selectGroup = { groupId -> homeStore.dispatch(ProxyHomeAction.SelectGroup(groupId)) },
                )
            },
        )
    }

    pendingToolDeletion?.let { tool ->
        val title = when (tool) {
            ProxyHomeServerTool.DeleteDuplicateServers -> stringResource(Res.string.proxy_server_list_delete_duplicates)
            ProxyHomeServerTool.DeleteInvalidServers -> stringResource(Res.string.proxy_server_list_delete_invalid)
            ProxyHomeServerTool.DeleteAllServers -> stringResource(Res.string.proxy_server_list_delete_all)
            else -> stringResource(Res.string.common_delete)
        }
        DeleteConfirmationDialog(
            show = true,
            title = title,
            onDismissRequest = { pendingToolDeletion = null },
            onConfirm = {
                pendingToolDeletion = null
                effectContextState.value?.confirmToolDeletion(tool)
                    ?.onFailure { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_action_failed)) }
            },
        )
    }

    SubscriptionGroupEditorDialog(
        show = subscriptionEditorVisible,
        group = editingSubscriptionGroup,
        nextGroupId = subscriptionCatalog.nextSubscriptionId,
        userAgentOptions = emptyList(),
        defaultUserAgent = DefaultSubscriptionUserAgent,
        defaultExpiryReminders = DefaultSubscriptionExpiryReminders,
        confirmDeletion = confirmDeletion,
        isManualGroup = editingManualGroup,
        onDismissRequest = {
            subscriptionEditorVisible = false
            editingSubscriptionGroup = null
            editingManualGroup = false
        },
        onDismissFinished = {},
        onSave = { draft, isNew ->
            val refreshWhenPreviouslyManual = editingSubscriptionGroup?.url.isNullOrBlank()
            scope.launch {
                runCatchingCancellable { onSaveSubscriptionGroup(draft, isNew, refreshWhenPreviouslyManual) }
                    .onSuccess { result ->
                        val saved = result.savedSubscription
                        if (result.shouldStartRefresh && saved != null) {
                            onUpdateSubscriptionById(saved.id)
                        } else if (saved == null) {
                            reportFailure(desktopText(Res.string.desktop_home_group_not_found))
                        }
                    }
                    .onFailure { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_group_save_failed)) }
            }
        },
        onDelete = { group ->
            subscriptionEditorVisible = false
            requestDesktopProxyHomeSubscriptionDeletion(
                subscriptionId = group.id,
                selectedGroupId = homeUiState.selectedGroupId,
                requestDelete = {
                    scope.launch {
                        runCatchingCancellable { onDeleteSubscription(group.id) }
                            .onFailure { error -> reportFailure(error.message ?: desktopText(Res.string.desktop_home_group_delete_failed)) }
                    }
                },
                selectGroup = { groupId -> homeStore.dispatch(ProxyHomeAction.SelectGroup(groupId)) },
            )
        },
        onInvalidUrl = { reportFailure(invalidSubscriptionUrlMessage) },
    )
}

internal fun requestDesktopProxyHomeSubscriptionDeletion(
    subscriptionId: Int,
    selectedGroupId: String?,
    requestDelete: () -> Unit,
    selectGroup: (String) -> Unit,
) {
    requestDelete()
    if (selectedGroupId == DesktopProxyGroupIds.subscription(subscriptionId)) {
        selectGroup(DesktopProxyGroupIds.Manual)
    }
}

internal fun desktopProxyHomeTunnelSnapshot(running: Boolean, connecting: Boolean): TunnelSnapshot = TunnelSnapshot(
    phase = when {
        running -> TunnelPhase.Connected
        connecting -> TunnelPhase.Connecting
        else -> TunnelPhase.Disconnected
    },
)

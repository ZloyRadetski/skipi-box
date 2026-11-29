// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import app.skipi.app.home.ProxyHomeServerMove
import app.skipi.app.home.resolveProxyHomeServerDrag
import app.skipi.app.home.resolveProxyHomeServerStep
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import app.LocalAppServices
import app.LocalAppStateStore
import app.LocalIsWideScreen
import app.LocalNavigator
import app.navigation.route
import app.skipi.ui.navigation.SkipiTool
import app.LocalProxyPageScrollToTopRequest
import app.LocalUpdateAppState
import app.AppState
import app.ProxyServerState
import app.SubscriptionGroupState
import app.R
import app.withTunnelStopped
import app.isTestingLatency
import app.activeTrafficConfig
import app.activeTunnelTargetDisplayName
import app.collectProxyHomeAppState
import app.modes.ProxyServerListSortDefault
import app.modes.ProxyServerListSortLatency
import app.modes.ProxyServerListSortName
import app.modes.ProxyServerListSortProtocol
import app.collectProxyServerListState
import ui.feedback.LocalAppHaptics
import engine.proxy.latency.ProxyServerLatencyTestMode
import features.proxy.server.model.Custom
import features.proxy.server.model.StrategyGroup
import features.proxy.server.usecase.ProxyServerLatencyTracker
import features.proxy.server.usecase.ProxyServiceResult
import features.proxy.server.usecase.restartProxyServiceAfterSelection
import features.proxy.server.usecase.runProxyServerLatencyTest
import features.proxy.server.usecase.applyProxySubscriptionUpdates
import features.subscription.DefaultSubscriptionGroupId
import features.subscription.SubscriptionGroupEditorDialog
import features.subscription.usecase.subscriptionUpdateMessage
import features.subscription.usecase.toSubscriptionFetchOptions
import features.subscription.usecase.AndroidSubscriptionRefreshBatchRunner
import features.subscription.usecase.updateSubscriptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import ui.AppTheme
import app.skipi.ui.layout.pageContentPaddingWithCutout
import app.skipi.ui.layout.pageListPadding
import app.skipi.ui.layout.pageWindowPadding
import app.skipi.ui.components.DeleteConfirmationDialog
import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyHomeTunnelIp
import app.skipi.app.home.resolveProxyHomeLatencyTimeoutMillis
import app.skipi.app.home.resolveProxyHomeLatencyUrl
import app.skipi.app.home.lookupHostAddress
import app.skipi.app.home.resolveTunnelIpWithServerFallback
import features.proxy.server.model.connectionEndpointOrNull
import features.tools.AndroidDiagnostics
import app.skipi.app.home.ProxyHomeAction
import app.skipi.app.proxy.ProxyServerStopOutcome
import app.skipi.app.proxy.proxyServerSingleDeleteRequiresStop
import app.skipi.app.proxy.proxySubscriptionGroupDeleteRequiresStop
import app.skipi.app.proxy.runSingleProxyServerDeleteWhenRequired
import app.skipi.app.proxy.runSubscriptionGroupDeleteWhenRequired
import app.skipi.app.home.moveProxyHomeItem
import app.skipi.app.store.SharedApplicationAction
import app.skipi.app.store.SharedApplicationActionOutcome
import app.skipi.app.home.ProxyHomeEffect
import app.skipi.app.home.ProxyHomeEffectHandler
import app.skipi.app.home.ProxyHomeImportSource
import app.skipi.app.home.ProxyHomeInput
import app.skipi.app.home.ProxyHomePresentation
import app.skipi.app.home.ProxyHomeQrPayload
import app.skipi.app.home.ProxyHomeServerKind
import app.skipi.app.home.ProxyHomeServerTool
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.ProxyHomeStore
import app.skipi.app.home.reduceProxyHomePresentation
import app.skipi.ui.home.ProxyHomeScreen
import app.skipi.ui.home.rememberSaveableProxyHomePresentation
import app.skipi.ui.home.rememberSaveableProxyHomeDialogsState
import data.repository.toSubscriptionRecord
import app.skipi.ui.text.formatTemplate
import platform.TunnelConnectRequest
import platform.TunnelFailure
import platform.TunnelPhase
import platform.TunnelSnapshot
import features.proxy.server.model.StrategyGroupConstants
import features.proxy.server.usecase.ProxyServerCopyTextResult
import features.proxy.server.usecase.ProxyServerCopyTextType
import features.proxy.server.usecase.proxyServerCopyText
import app.skipi.ui.server.validation.rememberProxyServerValidationMessageResolver
import features.settings.currentTunnelMemoryPssKb
import features.settings.formatTunnelMemory
import app.proxyServerIdFromOutboundTag
import app.navigation.TrafficConfigEditorSection
import ui.clipboard.setPlainText
import java.net.URI
import utils.runCatchingCancellable

private const val ProxyServerEditResultKey = "proxy-server-edit-result"

@Composable
fun ProxyServerListPage(
    padding: PaddingValues,
    floatingNavigationBottomInset: Dp = 0.dp,
) {
    val isWideScreen = LocalIsWideScreen.current
    val scrollToTopRequest = LocalProxyPageScrollToTopRequest.current
    val stateStore = LocalAppStateStore.current
    val appState by stateStore.collectProxyHomeAppState()
    val proxyListState by stateStore.collectProxyServerListState()
    val updateAppState = LocalUpdateAppState.current
    val latestUpdateAppState = rememberUpdatedState(updateAppState)
    val navigator = LocalNavigator.current
    val services = LocalAppServices.current
    val proxyLatencyTester = services.proxyLatencyTester
    val qrScanner = services.qrScanner
    val subscriptionFetcher = services.subscriptionFetcher
    val proxyEngine = services.proxyEngine
    val proxyServiceUseCase = services.proxyServiceUseCase
    val proxyServerImportFileUseCase = services.proxyServerImportFileUseCase
    val tipNotifier = services.tipNotifier
    val haptics = LocalAppHaptics.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val serviceRestartMutex = remember { Mutex() }
    val subscriptionRefreshBatchRunner = remember(stateStore, subscriptionFetcher, services) {
        AndroidSubscriptionRefreshBatchRunner(
            captureGroups = { stateStore.state.value.subscriptionGroups },
            onBeforeEligibility = {
                services.appScope.launch(Dispatchers.IO) {
                    runCatchingCancellable { services.appUpdateCheckCoordinator.checkLatestRelease() }
                }
            },
            fetchOptions = { group -> stateStore.state.value.toSubscriptionFetchOptions(group) },
            fetchResponse = { url, userAgent, options ->
                subscriptionFetcher.fetchResponse(url, userAgent, options)
            },
            fetchAutomaticResource = { url, userAgent, options ->
                subscriptionFetcher.fetchResponse(url, userAgent, options, automaticResource = true)
            },
            onCommitUpdates = { updates, updatedAtMillis ->
                applyProxySubscriptionUpdates(
                    stateStore = stateStore,
                    updates = updates,
                    updatedAtMillis = updatedAtMillis,
                    updateAppState = latestUpdateAppState.value,
                )
            },
        )
    }
    val subscriptionRefreshBatchProgress by subscriptionRefreshBatchRunner.progress.collectAsState()

    // Seed once from the persisted selected server. The presentation saver retains a valid
    // restored or user-selected group; the host's synchronously loaded list supplies the
    // process-death fallback when no matching decoded server record exists.
    val initialSelectedGroupId = remember {
        initialAndroidProxyHomeGroupId(
            selectedProxyServerId = proxyListState.selectedProxyServerId,
            proxyServers = proxyListState.proxyServers,
        )
    }
    var homePresentation by rememberSaveableProxyHomePresentation(
        ProxyHomePresentation(selectedGroupId = initialSelectedGroupId.toString()),
    )
    val selectedGroupId = homePresentation.selectedGroupId
        ?.toIntOrNull()
        ?: initialSelectedGroupId
    val searchValue = homePresentation.searchQuery

    fun updateHomePresentation(action: ProxyHomeAction) {
        homePresentation = reduceProxyHomePresentation(homePresentation, action)
    }
    var serviceOperationInProgress by remember { mutableStateOf(false) }
    var homeDialogs by rememberSaveableProxyHomeDialogsState<
        ProxyServerState,
        SubscriptionGroupState,
        ProxyServerListToolAction,
        Int,
    >()
    var pingingGroupIds by remember { mutableStateOf(emptySet<Int>()) }
    var refreshingSubscriptionGroupIds by remember { mutableStateOf(emptySet<Int>()) }
    var activeGlobalLatencyJob by remember { mutableStateOf<Job?>(null) }
    var activeGlobalLatencyRunId by remember { mutableStateOf<Long?>(null) }
    var latencyRunCounter by remember { mutableStateOf(0L) }
    val activeGroupLatencyJobs = remember { mutableStateMapOf<Int, Job>() }
    val activeGroupLatencyRunIds = remember { mutableStateMapOf<Int, Long>() }
    fun hasActiveLatencyTests(): Boolean =
        stateStore.state.value.proxyServers.any { it.isTestingLatency } ||
            activeGlobalLatencyJob?.isActive == true ||
            activeGroupLatencyJobs.values.any { it.isActive }

    // The live-connection probe is its own single run: it never counts as a bulk test, so a quick
    // second tap on the ping button can start the group run while it is still going.
    var connectionTestingServerId by remember { mutableStateOf<Int?>(null) }
    var connectionLatencyJob by remember { mutableStateOf<Job?>(null) }
    fun cancelConnectionLatencyTest() {
        connectionLatencyJob?.cancel()
        connectionLatencyJob = null
        connectionTestingServerId = null
    }

    fun allocateLatencyRunId(): Long {
        // A bulk run measures the selected server too; the probe must not overwrite its result later.
        cancelConnectionLatencyTest()
        latencyRunCounter += 1L
        return latencyRunCounter
    }
    val servers = proxyListState.proxyServers
    val editingSubscriptionGroup = homeDialogs.editingSubscriptionGroupId?.let { groupId ->
        proxyListState.subscriptionGroups.firstOrNull { group -> group.id == groupId }
    }
    val selectedServerId = proxyListState.selectedProxyServerId
    val selectedServer = servers.firstOrNull { server -> server.id == selectedServerId }
    val proxyRunning = proxyListState.proxyRunning
    val context = LocalContext.current.applicationContext
    val tunnelController = services.tunnelController
    val activeTunnelSample by produceActiveTunnelRuntimeSample(context, proxyRunning)
    val activeOutboundTag = activeTunnelSample?.outboundTag
    val allGroupName = stringResource(R.string.proxy_server_list_all)
    val defaultGroupName = stringResource(R.string.subscription_default_group)
    val autoBalancerGroupName = stringResource(R.string.proxy_server_list_auto_balancers)
    val unknownGroupName = stringResource(R.string.common_unknown_group)
    val invalidSubscriptionUrlMessage = stringResource(R.string.subscription_invalid_url)
    val messages = proxyServerListMessages()
    val tunnelResetCompletedMessage = stringResource(R.string.settings_reset_tunnel_completed)
    val tunnelResetFailedMessage = stringResource(R.string.settings_reset_tunnel_failed)
    val latestMessages = rememberUpdatedState(messages)
    val validationMessageOf = rememberProxyServerValidationMessageResolver()
    fun runProxyServiceOperation(operation: suspend () -> Unit) {
        if (serviceOperationInProgress) return
        serviceOperationInProgress = true
        services.appScope.launch {
            try {
                operation()
            } finally {
                withContext(Dispatchers.Main.immediate) {
                    serviceOperationInProgress = false
                }
            }
        }
    }

    fun toggleProxyFromConnectionPanel() {
        haptics.vpnToggle()
        ProxyServerLatencyTracker.cancelAll()
        activeGlobalLatencyJob?.cancel()
        activeGlobalLatencyJob = null
        activeGlobalLatencyRunId = null
        activeGroupLatencyJobs.values.forEach { it.cancel() }
        activeGroupLatencyJobs.clear()
        activeGroupLatencyRunIds.clear()
        pingingGroupIds = emptySet()
        runProxyServiceOperation {
            val currentState = stateStore.state.value
            val snapshot = tunnelController.snapshot()
            val result = when (snapshot.phase) {
                TunnelPhase.Connected -> tunnelController.disconnect()
                TunnelPhase.Failed -> Result.failure(
                    IllegalStateException(snapshot.failure?.message ?: "Failed to read Android VPN state"),
                )

                else -> {
                    val activeServer = currentState.proxyServers
                        .firstOrNull { server -> server.id == currentState.selectedProxyServerId }
                        ?: selectedServer
                    if (activeServer == null) {
                        tipNotifier.show(messages.selectServerFirst)
                        return@runProxyServiceOperation
                    }
                    tunnelController.connect(TunnelConnectRequest(activeServer.id.toString()))
                }
            }
            result.onSuccess {
                val currentPhase = tunnelController.snapshot().phase
                tipNotifier.show(
                    if (currentPhase == TunnelPhase.Connected) messages.serviceStarted else messages.serviceStopped,
                )
            }.onFailure { error ->
                updateAppState { state -> state.copy(proxyRunning = false) }
                tipNotifier.showError(error, messages.serviceStopped)
            }
        }
    }

    fun restartProxyServiceSilently(previousServerId: Int, serverId: Int) {
        restartProxyServiceAfterSelection(
            previousServerId = previousServerId,
            serverId = serverId,
            scope = services.appScope,
            serviceRestartMutex = serviceRestartMutex,
            stateStore = stateStore,
            proxyEngine = proxyEngine,
            updateAppState = updateAppState,
        )
    }

    LaunchedEffect(stateStore, proxyEngine) {
        observeHomeServerSelectionChanges(stateStore.state) { previousServerId, serverId ->
            restartProxyServiceSilently(previousServerId, serverId)
        }.join()
    }

    fun cancelAllLatencyTests() {
        ProxyServerLatencyTracker.cancelAll()
        activeGlobalLatencyJob?.cancel()
        activeGlobalLatencyJob = null
        activeGlobalLatencyRunId = null
        activeGroupLatencyJobs.values.forEach { it.cancel() }
        activeGroupLatencyJobs.clear()
        activeGroupLatencyRunIds.clear()
        pingingGroupIds = emptySet()
        services.appScope.launch {
            tipNotifier.show(latestMessages.value.latencyCancelled)
        }
    }

    fun startProxyServerLatencyTest(
        targetServers: List<ProxyServerState>,
        mode: ProxyServerLatencyTestMode,
        doneTemplate: String,
        showSingleResult: Boolean = false,
        onFinished: (() -> Unit)? = null,
    ): Job {
        val latencyMessages = latestMessages.value
        val runId = allocateLatencyRunId()
        activeGlobalLatencyRunId = runId
        val job = runProxyServerLatencyTest(
            targetServers = targetServers,
            mode = mode,
            doneTemplate = doneTemplate,
            showSingleResult = showSingleResult,
            scope = services.appScope,
            stateStore = stateStore,
            updateAppState = updateAppState,
            proxyLatencyTester = proxyLatencyTester,
            tipNotifier = tipNotifier,
            noTestableServersMessage = latencyMessages.noTestableServers,
            latencyResultTemplate = latencyMessages.latencyResultTemplate,
            latencyFailedMessage = latencyMessages.latencyFailed,
            groupWithoutMembersMessage = latencyMessages.groupWithoutMembers,
            onFinished = {
                if (activeGlobalLatencyRunId == runId) {
                    activeGlobalLatencyJob = null
                    activeGlobalLatencyRunId = null
                }
                onFinished?.invoke()
            },
        )
        if (activeGlobalLatencyRunId == runId) activeGlobalLatencyJob = job
        return job
    }

    fun testProxyServerLatency(
        targetServers: List<ProxyServerState>,
        mode: ProxyServerLatencyTestMode,
        doneTemplate: String,
        showSingleResult: Boolean = false,
        onFinished: (() -> Unit)? = null,
    ): Job? {
        if (hasActiveLatencyTests()) {
            services.appScope.launch { tipNotifier.show(latestMessages.value.pingInProgress) }
            return null
        }
        return startProxyServerLatencyTest(
            targetServers = targetServers,
            mode = mode,
            doneTemplate = doneTemplate,
            showSingleResult = showSingleResult,
            onFinished = onFinished,
        )
    }

    suspend fun updateSubscription(groupId: Int) {
        val group = stateStore.state.value.subscriptionGroups.firstOrNull { it.id == groupId }
            ?: return
        refreshingSubscriptionGroupIds = refreshingSubscriptionGroupIds + groupId
        try {
            val result = updateSubscriptions(
                groups = listOf(group),
                subscriptionFetcher = subscriptionFetcher,
                fetchOptions = { subscription ->
                    stateStore.state.value.toSubscriptionFetchOptions(subscription)
                },
            )
            if (result.updates.isNotEmpty()) {
                applyProxySubscriptionUpdates(
                    stateStore = stateStore,
                    updates = result.updates,
                    updatedAtMillis = result.updatedAtMillis,
                    updateAppState = updateAppState,
                )
            }
            tipNotifier.show(
                subscriptionUpdateMessage(
                    result = result,
                    successTemplate = messages.subscriptionUpdateResultTemplate,
                    failedTemplate = messages.subscriptionUpdateResultWithFailedTemplate,
                ),
            )
        } finally {
            refreshingSubscriptionGroupIds = refreshingSubscriptionGroupIds - groupId
        }
    }

    suspend fun updateAllSubscriptions() {
        val result = subscriptionRefreshBatchRunner.run()
        if (result.updates.isEmpty() && result.failures.isEmpty()) {
            tipNotifier.show(messages.noSubscriptionUpdates)
        } else {
            tipNotifier.show(
                subscriptionUpdateMessage(
                    result = result,
                    successTemplate = messages.subscriptionUpdateResultTemplate,
                    failedTemplate = messages.subscriptionUpdateResultWithFailedTemplate,
                ),
            )
        }
    }

    fun pingSubscription(groupId: Int) {
        if (pingingGroupIds.contains(groupId)) {
            activeGroupLatencyJobs.remove(groupId)?.cancel()
            activeGroupLatencyRunIds.remove(groupId)
            pingingGroupIds = pingingGroupIds - groupId
            services.appScope.launch {
                tipNotifier.show(latestMessages.value.latencyCancelled)
            }
            return
        }
        if (hasActiveLatencyTests()) {
            services.appScope.launch { tipNotifier.show(latestMessages.value.pingInProgress) }
            return
        }
        val mode = resolveLatencyTestMode(proxyListState.subscriptionPingMode)
        val doneTemplate = resolveLatencyDoneTemplate(
            mode = mode,
            latencyDoneTemplate = latestMessages.value.latencyDoneTemplate,
            realConnectionDoneTemplate = latestMessages.value.realConnectionDoneTemplate,
        )
        pingingGroupIds = pingingGroupIds + groupId
        val runId = allocateLatencyRunId()
        activeGroupLatencyRunIds[groupId] = runId
        val job = runProxyServerLatencyTest(
            targetServers = servers.filter { server -> server.groupId == groupId },
            mode = mode,
            doneTemplate = doneTemplate,
            showSingleResult = false,
            scope = services.appScope,
            stateStore = stateStore,
            updateAppState = updateAppState,
            proxyLatencyTester = proxyLatencyTester,
            tipNotifier = tipNotifier,
            noTestableServersMessage = latestMessages.value.noTestableServers,
            latencyResultTemplate = latestMessages.value.latencyResultTemplate,
            latencyFailedMessage = latestMessages.value.latencyFailed,
            groupWithoutMembersMessage = latestMessages.value.groupWithoutMembers,
            onFinished = {
                if (activeGroupLatencyRunIds[groupId] == runId) {
                    activeGroupLatencyJobs.remove(groupId)
                    activeGroupLatencyRunIds.remove(groupId)
                    pingingGroupIds = pingingGroupIds - groupId
                }
            },
        )
        if (activeGroupLatencyRunIds[groupId] == runId) activeGroupLatencyJobs[groupId] = job
    }

    fun deleteProxyServer(server: ProxyServerState) {
        val remarks = server.server.getInfo().remarks
        val stateSnapshot = stateStore.state.value
        val mustStop = proxyServerSingleDeleteRequiresStop(
            serverId = server.id,
            selectedServerId = stateSnapshot.selectedProxyServerId,
            serviceRunning = stateSnapshot.proxyRunning,
        )
        val operation: suspend () -> Unit = {
            var successfulStop: ProxyServiceResult.Success? = null
            runSingleProxyServerDeleteWhenRequired(
                serverId = server.id,
                selectedServerId = stateSnapshot.selectedProxyServerId,
                serviceRunning = stateSnapshot.proxyRunning,
                serviceOperationInProgress = serviceOperationInProgress,
                stopService = {
                    when (val result = proxyServiceUseCase.stop(stateStore.state.value.runMode)) {
                        is ProxyServiceResult.Success -> {
                            successfulStop = result
                            ProxyServerStopOutcome.Stopped
                        }

                        ProxyServiceResult.MissingServer -> ProxyServerStopOutcome.MissingServer
                        is ProxyServiceResult.Failed -> ProxyServerStopOutcome.Failed(result.error)
                    }
                },
                dispatchDeleteIfPresent = {
                    if (stateStore.currentState.proxyServers.none { it.id == server.id }) {
                        false
                    } else {
                        services.sharedApplicationStore.dispatch(SharedApplicationAction.RemoveProxyServer(server.id))
                        true
                    }
                },
                applyStopState = {
                    val stopResult = checkNotNull(successfulStop)
                    updateAppState { state ->
                        state.copy(
                            proxyRunning = stopResult.proxyRunning,
                            localProxyPort = stopResult.appState?.localProxyPort ?: state.localProxyPort,
                        )
                    }
                },
                onDeleted = {
                    if (mustStop) {
                        tipNotifier.show(messages.deletedTemplate.formatTemplate("name" to remarks))
                    } else {
                        services.appScope.launch {
                            tipNotifier.show(messages.deletedTemplate.formatTemplate("name" to remarks))
                        }
                    }
                },
                onMissingServer = { tipNotifier.show(messages.selectServerFirst) },
                onStopFailed = { error ->
                    updateAppState { state -> state.copy(proxyRunning = false) }
                    tipNotifier.showError(error, messages.serviceStopped)
                },
            )
        }

        if (mustStop) runProxyServiceOperation { operation() }
        else services.appScope.launch(start = CoroutineStart.UNDISPATCHED) { operation() }
    }

    fun requestProxyServerDeletion(server: ProxyServerState) {
        if (proxyListState.enableDeletionConfirmation) {
            homeDialogs = homeDialogs.copy(pendingServerDeletion = server)
        } else {
            deleteProxyServer(server)
        }
    }

    fun deleteSubscriptionGroup(group: SubscriptionGroupState) {
        if (group.builtIn) return
        if (serviceOperationInProgress) return
        val groupName = group.name
        val stateSnapshot = stateStore.state.value
        val groupServerIds = stateSnapshot.proxyServers.filter { it.groupId == group.id }.map { it.id }.toSet()
        val mustStop = proxySubscriptionGroupDeleteRequiresStop(
            groupServerIds = groupServerIds,
            selectedServerId = stateSnapshot.selectedProxyServerId,
            serviceRunning = stateSnapshot.proxyRunning,
        )

        val operation: suspend () -> Unit = {
            var successfulStop: ProxyServiceResult.Success? = null
            runSubscriptionGroupDeleteWhenRequired(
                groupServerIds = groupServerIds,
                selectedServerId = stateSnapshot.selectedProxyServerId,
                serviceRunning = stateSnapshot.proxyRunning,
                serviceOperationInProgress = serviceOperationInProgress,
                groupIsBuiltIn = group.builtIn,
                stopService = {
                    when (val result = proxyServiceUseCase.stop(stateStore.state.value.runMode)) {
                        is ProxyServiceResult.Success -> {
                            successfulStop = result
                            ProxyServerStopOutcome.Stopped
                        }

                        ProxyServiceResult.MissingServer -> ProxyServerStopOutcome.MissingServer
                        is ProxyServiceResult.Failed -> ProxyServerStopOutcome.Failed(result.error)
                    }
                },
                deleteGroupIfPresent = {
                    if (stateStore.currentState.subscriptionGroups.none { it.id == group.id && !it.builtIn }) {
                        false
                    } else {
                        services.sharedApplicationStore.subscriptionEditorController.remove(group.id)
                        true
                    }
                },
                applyStopState = {
                    val stopResult = checkNotNull(successfulStop)
                    updateAppState { state ->
                        state.copy(
                            proxyRunning = stopResult.proxyRunning,
                            localProxyPort = stopResult.appState?.localProxyPort ?: state.localProxyPort,
                        )
                    }
                },
                onDeleted = {
                    if (selectedGroupId == group.id) {
                        updateHomePresentation(ProxyHomeAction.SelectGroup(DefaultSubscriptionGroupId.toString()))
                    }
                    tipNotifier.show(messages.deletedTemplate.formatTemplate("name" to groupName))
                },
                onMissingServer = { tipNotifier.show(messages.selectServerFirst) },
                onStopFailed = { error ->
                    updateAppState { state -> state.copy(proxyRunning = false) }
                    tipNotifier.showError(error, messages.serviceStopped)
                },
                onDeleteError = { error -> tipNotifier.showError(error) },
            )
        }

        if (mustStop) runProxyServiceOperation { operation() }
        else services.appScope.launch { operation() }
    }

    features.config.HomeProfileProxyGroupEditResultHandler()
    ProxyServerEditResultHandler(
        navigator = navigator,
        resultKey = ProxyServerEditResultKey,
        messages = messages,
        sharedApplicationStore = services.sharedApplicationStore,
        tipNotifier = tipNotifier,
        onSelectedGroupIdChange = { groupId ->
            updateHomePresentation(ProxyHomeAction.SelectGroup(groupId.toString()))
        },
    )

    // Selection-independent: a swipe or a keystroke must not rebuild the Home projection.
    // Starting the VPN changes runtime fields of the state several times; none of them may regroup the servers.
    val homeCatalogCache = remember { ProxyHomeCatalogCache() }
    val homeGroupState = homeCatalogCache.homeGroups(
        state = proxyListState,
        allGroupName = allGroupName,
        defaultGroupName = defaultGroupName,
        autoBalancerGroupName = autoBalancerGroupName,
    )
    // Selection-dependent grouping is needed only when an action runs, so it is built on demand.
    fun groupStateForActions() = proxyServerListGroups(
        state = proxyListState,
        selectedGroupId = selectedGroupId,
        searchValue = searchValue,
        allGroupName = allGroupName,
        defaultGroupName = defaultGroupName,
        autoBalancerGroupName = autoBalancerGroupName,
    )
    val homeServerSummaryFormatter = rememberProxyServerListItemTextFormatter(
        groupNames = homeGroupState.groupNames,
        unknownGroupName = unknownGroupName,
    )
    var measuredTunnelSnapshot by remember { mutableStateOf(TunnelSnapshot()) }
    LaunchedEffect(tunnelController, proxyRunning, serviceOperationInProgress) {
        do {
            measuredTunnelSnapshot = runCatchingCancellable { tunnelController.snapshot() }
                .getOrElse { failure ->
                    TunnelSnapshot(
                        phase = TunnelPhase.Failed,
                        failure = TunnelFailure(
                            code = "android_tunnel_snapshot_failed",
                            message = failure.message ?: "Could not read Android VPN state.",
                            recoverable = true,
                        ),
                    )
                }
            if (!serviceOperationInProgress) break
            kotlinx.coroutines.delay(250)
        } while (true)
    }
    val tunnelSnapshot = measuredTunnelSnapshot
    val connectionClock = remember(context) { (context.applicationContext as app.SkipiApplication).connectionClock }
    val memoryLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val tunnelMemoryKb by produceState(
        initialValue = 0L,
        context,
        proxyRunning,
        proxyListState.showTunnelMemoryOnHome,
        memoryLifecycleOwner,
    ) {
        // The key changes with both flags, so a disabled counter needs no polling loop at all.
        if (!proxyRunning || !proxyListState.showTunnelMemoryOnHome) {
            value = 0L
            return@produceState
        }
        // Poll only while the app is visible: a backgrounded screen must not wake the CPU every 3 s.
        memoryLifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                // Reflection, JSON and a binder call: keep them off the UI thread.
                value = kotlinx.coroutines.withContext(Dispatchers.IO) { context.currentTunnelMemoryPssKb() }
                kotlinx.coroutines.delay(3_000)
            }
        }
    }
    val runtimeOutboundMetric = if (
        proxyRunning && proxyListState.showTunnelMemoryOnHome && tunnelMemoryKb > 0L
    ) {
        formatTunnelMemory(tunnelMemoryKb)
    } else {
        null
    }
    // The address is re-resolved whenever the tunnel (re)starts or another server becomes active, and
    // not at all while the tile is switched off.
    val tunnelIp by produceState<ProxyHomeTunnelIp?>(
        initialValue = null,
        context,
        proxyRunning,
        proxyListState.showTunnelIpOnHome,
        appState.selectedProxyServerId,
    ) {
        value = null
        if (!proxyRunning || !proxyListState.showTunnelIpOnHome) return@produceState
        // The tile shows the config's server address (a domain resolved) until the public one is known.
        val serverHost = appState.proxyServers.firstOrNull { it.id == appState.selectedProxyServerId }
            ?.server?.connectionEndpointOrNull()?.host
        resolveTunnelIpWithServerFallback(
            serverHost = serverHost,
            lookupHost = ::lookupHostAddress,
            publish = { value = it },
            fetch = { AndroidDiagnostics.fetchIpInfo(context) },
        )
    }
    val directName = stringResource(R.string.routing_outbound_direct)
    val blockName = stringResource(R.string.routing_outbound_block)
    // Only shown while the tunnel runs, and resolving it applies the active profile to every server.
    val activeTunnelTitle = remember(appState, activeTunnelSample, directName, blockName, proxyRunning) {
        if (!proxyRunning) {
            ""
        } else {
            appState.activeTunnelTargetDisplayName(
                runtime = activeTunnelSample?.runtime,
                activeOutboundTag = activeTunnelSample?.outboundTag,
                directName = directName,
                blockName = blockName,
            )
        }
    }
    val homeInput = remember(
        appState,
        proxyListState,
        homeGroupState,
        tunnelSnapshot,
        serviceOperationInProgress,
        refreshingSubscriptionGroupIds + subscriptionRefreshBatchProgress.refreshingSubscriptionIds,
        pingingGroupIds,
        homeServerSummaryFormatter,
        runtimeOutboundMetric,
        tunnelIp,
        activeTunnelTitle,
        connectionTestingServerId,
    ) {
        val refreshingIds = refreshingSubscriptionGroupIds + subscriptionRefreshBatchProgress.refreshingSubscriptionIds
        appState.toProxyHomeInput(
            groupState = homeGroupState,
            tunnelSnapshot = tunnelSnapshot,
            tunnelBusy = serviceOperationInProgress,
            isTestingLatency = proxyListState.proxyServers.any { it.isTestingLatency },
            refreshingSubscriptionGroupIds = refreshingIds,
            pingingSubscriptionGroupIds = pingingGroupIds,
            presentationFormatter = homeServerSummaryFormatter,
            runtimeOutboundMetric = runtimeOutboundMetric,
            tunnelIp = tunnelIp,
            catalog = homeCatalogCache.catalog(
                appState = appState,
                groupState = homeGroupState,
                refreshing = refreshingIds,
                pinging = pingingGroupIds,
                formatter = homeServerSummaryFormatter,
            ),
        ).let { input ->
            if (proxyRunning) input.copy(selectedServerTitle = activeTunnelTitle) else input
        }.let { input ->
            val probedId = connectionTestingServerId?.toString()
            if (probedId == null) {
                input
            } else {
                input.copy(
                    servers = input.servers.map { server ->
                        if (server.id == probedId) server.copy(latencyTesting = true) else server
                    },
                )
            }
        }.copy(connectedSince = connectionClock.update(proxyRunning))
    }
    val latestHomeInput = rememberUpdatedState(homeInput)
    val homeStoreReference = remember { mutableStateOf<ProxyHomeStore?>(null) }
    val latencyCoordinator = remember {
        ProxyHomeLatencyCoordinator(
            getSubscriptionPingMode = { stateStore.state.value.subscriptionPingMode },
            getLatencyDoneTemplate = { latestMessages.value.latencyDoneTemplate },
            getRealConnectionDoneTemplate = { latestMessages.value.realConnectionDoneTemplate },
            getAllServers = { stateStore.state.value.proxyServers },
            getGroupMemberIds = { groupId ->
                latestHomeInput.value.groups.firstOrNull { it.id == groupId }?.serverIds
            },
            isHostBusy = { hasActiveLatencyTests() },
            launchTest = { targets, mode, template, onFinished ->
                startProxyServerLatencyTest(
                    targetServers = targets,
                    mode = mode,
                    doneTemplate = template,
                    showSingleResult = false,
                    onFinished = onFinished,
                )
            },
            onCancel = {
                cancelAllLatencyTests()
            },
        )
    }
    /** Carries out a resolved move; the failure to report, or null when it was made or is a step off the group, which is ignored. */
    fun moveServer(move: ProxyHomeServerMove): Result<Unit>? = when (move) {
        is ProxyHomeServerMove.Swap -> {
            services.sharedApplicationStore.dispatch(
                SharedApplicationAction.UpdateProxyServers { current ->
                    moveProxyHomeItem(items = current, fromId = move.fromId, toId = move.toId, idOf = { it.id })
                },
            )
            null
        }
        ProxyHomeServerMove.NotDefaultSort ->
            Result.failure(IllegalStateException("Server reordering is only available in the default sort."))
        ProxyHomeServerMove.OutOfRange -> null
        ProxyHomeServerMove.SameServer, ProxyHomeServerMove.NotVisible ->
            Result.failure(IllegalStateException("The dragged servers are no longer visible."))
    }
    val latestEffectHandler = rememberUpdatedState(
        ProxyHomeEffectHandler { effect ->
            try {
                when (effect) {
                    ProxyHomeEffect.ToggleTunnel -> toggleProxyFromConnectionPanel()
                    is ProxyHomeEffect.SelectServer -> {
                        val serverId = effect.serverId.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid server ID."))
                        val server = stateStore.state.value.proxyServers.firstOrNull { it.id == serverId }
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalStateException("Proxy server no longer exists."))
                        if (serverId != stateStore.state.value.selectedProxyServerId) haptics.serverSelected()
                        val selectionResult = services.sharedApplicationStore.dispatchAndAwait(
                            SharedApplicationAction.SelectProxyServer(serverId),
                        )
                        when (val outcome = selectionResult.outcome) {
                            SharedApplicationActionOutcome.Completed -> Unit
                            is SharedApplicationActionOutcome.Rejected ->
                                return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException(outcome.reason))
                            is SharedApplicationActionOutcome.Failed ->
                                return@ProxyHomeEffectHandler Result.failure(IllegalStateException(outcome.reason))
                        }
                        val strategy = server.server as? StrategyGroup
                        if (strategy?.strategy == StrategyGroupConstants.TYPE_SELECT) {
                            homeDialogs = homeDialogs.copy(selectingGroupMemberForServer = server)
                        }
                    }
                    is ProxyHomeEffect.TestServer -> latencyCoordinator.testVisibleServers(listOf(effect.serverId))
                    is ProxyHomeEffect.TestConnection -> {
                        val serverId = effect.serverId.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid server ID."))
                        cancelConnectionLatencyTest()
                        connectionTestingServerId = serverId
                        val failedText = latestMessages.value.latencyFailed
                        val probe = services.appScope.launch {
                            val settings = stateStore.state.value
                            val millis = try {
                                AndroidDiagnostics.measureConnectionLatency(
                                    context = context,
                                    url = resolveProxyHomeLatencyUrl(settings.subscriptionPingUrl),
                                    timeoutMillis = resolveProxyHomeLatencyTimeoutMillis(
                                        settings.subscriptionPingTimeoutMillis,
                                    ).toLong(),
                                )
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                null
                            }
                            val text = millis?.let { "$it ms" } ?: failedText
                            stateStore.update(persist = false) { state ->
                                state.copy(
                                    proxyServers = state.proxyServers.map { server ->
                                        if (server.id == serverId) server.copy(latency = text) else server
                                    },
                                )
                            }
                            if (connectionTestingServerId == serverId) connectionTestingServerId = null
                        }
                        connectionLatencyJob = probe
                        Result.success(Unit)
                    }
                    is ProxyHomeEffect.TestVisibleServers -> latencyCoordinator.testVisibleServers(effect.serverIds)
                    is ProxyHomeEffect.TestGroup -> latencyCoordinator.testGroup(effect.groupId)
                    ProxyHomeEffect.CancelLatencyTests -> latencyCoordinator.cancel()
                    is ProxyHomeEffect.RefreshSubscription -> {
                        val groupId = effect.id.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid subscription ID."))
                        updateSubscription(groupId)
                    }
                    ProxyHomeEffect.RefreshAllSubscriptions -> updateAllSubscriptions()
                    is ProxyHomeEffect.PingSubscription -> {
                        val groupId = effect.id.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid subscription ID."))
                        pingSubscription(groupId)
                    }
                    is ProxyHomeEffect.ToggleSubscriptionEnabled -> {
                        val groupId = effect.id.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid subscription ID."))
                        services.appScope.launch {
                            val current = stateStore.state.value.subscriptionGroups.firstOrNull { it.id == groupId }
                                ?: return@launch
                            services.sharedApplicationStore.subscriptionEditorController.setEnabled(
                                subscriptionId = groupId,
                                enabled = !current.enabled,
                            )
                        }
                    }
                    is ProxyHomeEffect.AddServer -> {
                        val action = when (effect.kind) {
                            ProxyHomeServerKind.Http -> ProxyServerListAddAction.HTTP
                            ProxyHomeServerKind.Vmess -> ProxyServerListAddAction.VMess
                            ProxyHomeServerKind.Vless -> ProxyServerListAddAction.VLESS
                            ProxyHomeServerKind.Trojan -> ProxyServerListAddAction.Trojan
                            ProxyHomeServerKind.Shadowsocks -> ProxyServerListAddAction.Shadowsocks
                            ProxyHomeServerKind.Socks -> ProxyServerListAddAction.Socks
                            ProxyHomeServerKind.Hysteria2 -> ProxyServerListAddAction.Hysteria2
                            ProxyHomeServerKind.Masque -> ProxyServerListAddAction.Masque
                            ProxyHomeServerKind.Naive -> ProxyServerListAddAction.Naive
                            ProxyHomeServerKind.Wireguard -> ProxyServerListAddAction.Wireguard
                            ProxyHomeServerKind.AmneziaWg -> ProxyServerListAddAction.AmneziaWg
                            ProxyHomeServerKind.StrategyGroup -> ProxyServerListAddAction.StrategyGroup
                            ProxyHomeServerKind.ChainProxy -> ProxyServerListAddAction.ChainProxy
                            ProxyHomeServerKind.Custom -> ProxyServerListAddAction.Custom
                        }
                        handleProxyServerListAddAction(
                            action = action,
                            groupState = groupStateForActions(),
                            stateStore = stateStore,
                            updateAppState = updateAppState,
                            navigator = navigator,
                            qrScanner = qrScanner,
                            proxyServerImportFileUseCase = proxyServerImportFileUseCase,
                            subscriptionFetcher = subscriptionFetcher,
                            clipboard = clipboard,
                            tipNotifier = tipNotifier,
                            scope = scope,
                            backgroundScope = services.appScope,
                            messages = messages,
                            resultKey = ProxyServerEditResultKey,
                        )
                    }
                    ProxyHomeEffect.AddSubscription -> {
                        homeDialogs = homeDialogs.copy(editingSubscriptionGroupId = null)
                        homeDialogs = homeDialogs.copy(creatingSubscriptionGroup = true)
                        homeDialogs = homeDialogs.copy(creatingManualGroup = false)
                    }
                    is ProxyHomeEffect.ImportServers -> {
                        val action = when (effect.source) {
                            ProxyHomeImportSource.QrCode -> ProxyServerListAddAction.ScanQrCode
                            ProxyHomeImportSource.Clipboard -> ProxyServerListAddAction.Clipboard
                            ProxyHomeImportSource.File -> ProxyServerListAddAction.File
                            ProxyHomeImportSource.ManualInput -> return@ProxyHomeEffectHandler Result.failure(
                                IllegalArgumentException("Android does not provide manual text import."),
                            )
                        }
                        handleProxyServerListAddAction(
                            action = action,
                            groupState = groupStateForActions(),
                            stateStore = stateStore,
                            updateAppState = updateAppState,
                            navigator = navigator,
                            qrScanner = qrScanner,
                            proxyServerImportFileUseCase = proxyServerImportFileUseCase,
                            subscriptionFetcher = subscriptionFetcher,
                            clipboard = clipboard,
                            tipNotifier = tipNotifier,
                            scope = scope,
                            backgroundScope = services.appScope,
                            messages = messages,
                            resultKey = ProxyServerEditResultKey,
                        )
                    }
                    is ProxyHomeEffect.EditServer -> {
                        val server = effect.id.toIntOrNull()?.let { id ->
                            stateStore.state.value.proxyServers.firstOrNull { it.id == id }
                        } ?: return@ProxyHomeEffectHandler Result.failure(IllegalStateException("Proxy server no longer exists."))
                        val sourceTrafficConfigId = (server.server as? StrategyGroup)?.sourceTrafficConfigId
                        if (sourceTrafficConfigId != null) {
                            // The group itself, not the list of every group of its profile.
                            val opened = features.config.openProfileProxyGroupEditor(
                                navigator = navigator,
                                state = stateStore.state.value,
                                strategy = server.server as StrategyGroup,
                            )
                            if (!opened) {
                                navigator.push(
                                    app.navigation.Route.TrafficConfigSection(
                                        trafficConfigId = sourceTrafficConfigId,
                                        section = TrafficConfigEditorSection.ProxyGroups,
                                    ),
                                )
                            }
                        } else {
                            navigator.navigateForResult(
                                route = app.navigation.Route.ProxyServerEditor(
                                    ps = server.server,
                                    serverId = server.id,
                                    groupId = server.groupId,
                                    returnGroupId = selectedGroupId,
                                    resultKey = ProxyServerEditResultKey,
                                ),
                                requestKey = ProxyServerEditResultKey,
                            )
                        }
                    }
                    is ProxyHomeEffect.DeleteServer -> {
                        val server = effect.id.toIntOrNull()?.let { id ->
                            stateStore.state.value.proxyServers.firstOrNull { it.id == id }
                        } ?: return@ProxyHomeEffectHandler Result.failure(IllegalStateException("Proxy server no longer exists."))
                        requestProxyServerDeletion(server)
                    }
                    is ProxyHomeEffect.ShowServerQr,
                    is ProxyHomeEffect.CopyServer -> {
                        val serverId = when (effect) {
                            is ProxyHomeEffect.ShowServerQr -> effect.id
                            is ProxyHomeEffect.CopyServer -> effect.id
                        }.toIntOrNull() ?: return@ProxyHomeEffectHandler Result.failure(
                            IllegalArgumentException("Invalid server ID."),
                        )
                        val server = stateStore.state.value.proxyServers.firstOrNull { it.id == serverId }
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalStateException("Proxy server no longer exists."))
                        val format = when (effect) {
                            is ProxyHomeEffect.ShowServerQr -> ProxyHomeCopyFormat.QrCode
                            is ProxyHomeEffect.CopyServer -> effect.format
                        }
                        val issues = server.server.validateBasic()
                        if (issues.isNotEmpty()) {
                            tipNotifier.show(validationMessageOf(issues.first()))
                        } else {
                            val type = if (format == ProxyHomeCopyFormat.FullJson) {
                                ProxyServerCopyTextType.FullJson
                            } else {
                                ProxyServerCopyTextType.Url
                            }
                            when (val result = server.proxyServerCopyText(appState = stateStore.state.value, type = type)) {
                                is ProxyServerCopyTextResult.Success -> {
                                    if (format == ProxyHomeCopyFormat.QrCode) {
                                        homeDialogs = homeDialogs.copy(qrPayload = ProxyHomeQrPayload(server.server.getInfo().remarks, result.text))
                                    } else {
                                        clipboard.setPlainText(result.text)
                                        tipNotifier.show(messages.copied)
                                    }
                                }
                                ProxyServerCopyTextResult.Unsupported -> tipNotifier.show(messages.unsupported)
                                ProxyServerCopyTextResult.InvalidConfig -> tipNotifier.show(messages.configInvalid)
                            }
                        }
                    }
                    is ProxyHomeEffect.EditSubscription -> {
                        val groupId = effect.id.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid subscription ID."))
                        if (stateStore.state.value.subscriptionGroups.none { it.id == groupId }) {
                            return@ProxyHomeEffectHandler Result.failure(IllegalStateException("Subscription no longer exists."))
                        }
                        homeDialogs = homeDialogs.copy(editingSubscriptionGroupId = groupId)
                    }
                    is ProxyHomeEffect.EditGroup -> {
                        val requestedGroupId = effect.groupId
                        if (requestedGroupId == null) {
                            homeDialogs = homeDialogs.copy(editingSubscriptionGroupId = null)
                            homeDialogs = homeDialogs.copy(creatingSubscriptionGroup = false)
                            homeDialogs = homeDialogs.copy(creatingManualGroup = true)
                        } else {
                            val groupId = requestedGroupId.toIntOrNull()
                                ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid group ID."))
                            if (stateStore.state.value.subscriptionGroups.none { it.id == groupId }) {
                                return@ProxyHomeEffectHandler Result.failure(IllegalStateException("Group no longer exists."))
                            }
                            homeDialogs = homeDialogs.copy(editingSubscriptionGroupId = groupId)
                        }
                    }
                    is ProxyHomeEffect.DeleteGroup -> {
                        val groupId = effect.groupId.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid group ID."))
                        val group = stateStore.state.value.subscriptionGroups.firstOrNull { it.id == groupId }
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalStateException("Group no longer exists."))
                        if (group.builtIn) return@ProxyHomeEffectHandler Result.failure(
                            IllegalArgumentException("Built-in groups cannot be deleted."),
                        )
                        if (proxyListState.enableDeletionConfirmation) {
                            homeDialogs = homeDialogs.copy(pendingSubscriptionDeletion = group)
                        } else {
                            deleteSubscriptionGroup(group)
                            if (selectedGroupId == group.id) {
                                updateHomePresentation(
                                    ProxyHomeAction.SelectGroup(DefaultSubscriptionGroupId.toString()),
                                )
                            }
                        }
                    }
                    is ProxyHomeEffect.MoveGroup -> {
                        val groupId = effect.groupId.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid group ID."))
                        services.appScope.launch {
                            services.sharedApplicationStore.subscriptionEditorController.move(
                                groupId = groupId,
                                offset = effect.offset,
                                fixedGroupId = DefaultSubscriptionGroupId,
                            )
                        }
                    }
                    is ProxyHomeEffect.MoveServer -> {
                        val serverId = effect.serverId.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid server ID."))
                        val homeState = homeStoreReference.value?.uiState?.value
                        val orderedIds = homeState?.servers?.mapNotNull { it.id.toIntOrNull() }
                            ?: groupStateForActions().currentFilteredServers.map { it.id }
                        val move = resolveProxyHomeServerStep(
                            sortMode = homeState?.sortMode ?: ProxyHomeSortMode.Default,
                            visibleIds = orderedIds,
                            serverId = serverId,
                            offset = effect.offset,
                        )
                        // A step off the end of the group has always been ignored quietly here.
                        moveServer(move)?.let { failure -> return@ProxyHomeEffectHandler failure }
                    }
                    is ProxyHomeEffect.ReorderServer -> {
                        val fromServerId = effect.fromServerId.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid source server ID."))
                        val toServerId = effect.toServerId.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid target server ID."))
                        val currentHomeState = homeStoreReference.value?.uiState?.value
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalStateException("Home is not ready."))
                        val move = resolveProxyHomeServerDrag(
                            sortMode = currentHomeState.sortMode,
                            visibleIds = currentHomeState.servers.mapNotNull { server -> server.id.toIntOrNull() },
                            fromId = fromServerId,
                            toId = toServerId,
                        )
                        moveServer(move)?.let { failure -> return@ProxyHomeEffectHandler failure }
                    }
                    is ProxyHomeEffect.OpenStrategyMemberPicker -> {
                        val serverId = effect.serverId.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid server ID."))
                        val server = stateStore.state.value.proxyServers.firstOrNull { it.id == serverId }
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalStateException("Proxy server no longer exists."))
                        if (server.server !is StrategyGroup) return@ProxyHomeEffectHandler Result.failure(
                            IllegalArgumentException("This server is not a strategy group."),
                        )
                        homeDialogs = homeDialogs.copy(selectingGroupMemberForServer = server)
                    }
                    is ProxyHomeEffect.SelectStrategyMember -> {
                        val serverId = effect.serverId.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid server ID."))
                        val memberId = effect.memberId.toIntOrNull()
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalArgumentException("Invalid member ID."))
                        val target = stateStore.state.value.proxyServers.firstOrNull { it.id == serverId }
                            ?: return@ProxyHomeEffectHandler Result.failure(IllegalStateException("Proxy server no longer exists."))
                        if (target.server !is StrategyGroup) return@ProxyHomeEffectHandler Result.failure(
                            IllegalArgumentException("This server is not a strategy group."),
                        )
                        val actionResult = services.sharedApplicationStore.dispatchAndAwait(
                            SharedApplicationAction.UpdateProxyServers { current ->
                                current.map { candidate ->
                                    val strategyGroup = candidate.server as? StrategyGroup
                                    if (candidate.id == serverId && strategyGroup != null) {
                                        candidate.copy(server = strategyGroup.copy(selectedMemberId = memberId))
                                    } else {
                                        candidate
                                    }
                                }
                            },
                        )
                        if (actionResult.outcome is SharedApplicationActionOutcome.Completed &&
                            stateStore.state.value.proxyRunning
                        ) {
                            runProxyServiceOperation {
                                val currentState = stateStore.state.value
                                val currentSelected = currentState.proxyServers.firstOrNull { it.id == currentState.selectedProxyServerId }
                                proxyServiceUseCase.restart(state = currentState, selectedServer = currentSelected)
                            }
                        }
                    }
                    is ProxyHomeEffect.SetSort -> {
                        val sort = when (effect.mode) {
                            ProxyHomeSortMode.Default -> ProxyServerListSortDefault
                            ProxyHomeSortMode.Name -> ProxyServerListSortName
                            ProxyHomeSortMode.Latency -> ProxyServerListSortLatency
                            ProxyHomeSortMode.Protocol -> ProxyServerListSortProtocol
                        }
                        updateAppState { state -> state.copy(proxyServerListSort = sort) }
                    }
                    is ProxyHomeEffect.RunServerTool -> {
                        if (effect.tool == ProxyHomeServerTool.ResetTunnel) {
                            // The same full reset as Settings > Backup and reset: it never waits for a stuck stop.
                            // In the app scope: leaving Home must not cancel a reset half way.
                            services.appScope.launch {
                                when (val result = proxyServiceUseCase.forceShutdown()) {
                                    is ProxyServiceResult.Success, ProxyServiceResult.MissingServer -> {
                                        updateAppState { state -> state.withTunnelStopped() }
                                        tipNotifier.show(tunnelResetCompletedMessage)
                                    }
                                    is ProxyServiceResult.Failed -> tipNotifier.showError(result.error, tunnelResetFailedMessage)
                                }
                            }
                            return@ProxyHomeEffectHandler Result.success(Unit)
                        }
                        val action = when (effect.tool) {
                            ProxyHomeServerTool.RestartService -> ProxyServerListToolAction.RestartService
                            ProxyHomeServerTool.ResetTunnel -> error("Handled above")
                            ProxyHomeServerTool.UpdateSubscriptions -> ProxyServerListToolAction.UpdateSubscriptions
                            ProxyHomeServerTool.DeleteDuplicateServers -> ProxyServerListToolAction.DeleteDuplicateServers
                            ProxyHomeServerTool.DeleteInvalidServers -> ProxyServerListToolAction.DeleteInvalidServers
                            ProxyHomeServerTool.DeleteAllServers -> ProxyServerListToolAction.DeleteAllServers
                        }
                        if (action.isDeletion && proxyListState.enableDeletionConfirmation) {
                            homeDialogs = homeDialogs.copy(pendingToolDeletion = action)
                        } else if (action == ProxyServerListToolAction.UpdateSubscriptions) {
                            updateAllSubscriptions()
                        } else {
                            handleProxyServerListToolAction(
                                action = action,
                                groupState = groupStateForActions(),
                                selectedServer = stateStore.state.value.proxyServers.firstOrNull {
                                    it.id == stateStore.state.value.selectedProxyServerId
                                },
                                proxyListState = proxyListState,
                                stateStore = stateStore,
                                updateAppState = updateAppState,
                                subscriptionFetcher = subscriptionFetcher,
                                proxyServiceUseCase = proxyServiceUseCase,
                                clipboard = clipboard,
                                tipNotifier = tipNotifier,
                                scope = scope,
                                backgroundScope = services.appScope,
                                messages = messages,
                                serviceOperationInProgress = serviceOperationInProgress,
                                runProxyServiceOperation = ::runProxyServiceOperation,
                                onTestProxyServerLatency = { targets, mode, template, single ->
                                    testProxyServerLatency(targets, mode, template, single)
                                },
                            )
                        }
                    }
                    is ProxyHomeEffect.OpenExternalLink -> {
                        val safeUri = requireSafeExternalUri(effect.url)
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(safeUri.toASCIIString()))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
                Result.success(Unit)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                Result.failure(failure)
            }
        },
    )
    val androidEffectBridge = rememberUpdatedState(
        ProxyHomeAndroidEffectBridge(
            onToggleTunnel = { latestEffectHandler.value.handle(ProxyHomeEffect.ToggleTunnel) },
            onSelectServer = { serverId ->
                latestEffectHandler.value.handle(ProxyHomeEffect.SelectServer(serverId))
            },
            latencyCoordinator = latencyCoordinator,
            onOtherEffect = { effect -> latestEffectHandler.value.handle(effect) },
        ),
    )
    val homeStore = remember(stateStore) {
        ProxyHomeStore(
            initialInput = homeInput,
            initialPresentation = homePresentation,
            scope = scope,
            effectHandler = ProxyHomeEffectHandler { effect -> androidEffectBridge.value.handle(effect) },
        )
    }
    androidx.compose.runtime.SideEffect { homeStoreReference.value = homeStore }
    LaunchedEffect(homeStore, homeInput) { homeStore.updateInput(homeInput) }
    val homeUiState by homeStore.uiState.collectAsState()
    LaunchedEffect(homeStore, homeUiState.selectedGroupId, homeUiState.searchQuery, homeUiState.isSearchVisible) {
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
    val homeContentPadding = pageContentPaddingWithCutout(
        innerPadding = PaddingValues(0.dp),
        outerPadding = padding,
        isWideScreen = isWideScreen,
    )
    // The nested Scaffold may provide no top padding in edge-to-edge mode.
    val topSystemInset = WindowInsets.systemBars
        .union(WindowInsets.displayCutout)
        .asPaddingValues()
        .calculateTopPadding()
    val topToolbarPadding = maxOf(padding.calculateTopPadding(), topSystemInset).let { inset ->
        if (isWideScreen) inset else inset.coerceAtMost(40.dp)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topToolbarPadding)
            .pageWindowPadding(padding),
    ) {
        features.updater.ui.AppUpdateBanner()
        ProxyHomeScreen(
            store = homeStore,
            modifier = Modifier.weight(1f),
            contentPadding = homeContentPadding,
            topContentPadding = 0.dp,
            containerColor = Color.Transparent,
            floatingNavigationBottomInset = if (isWideScreen) {
                0.dp
            } else {
                maxOf(homeContentPadding.calculateBottomPadding(), floatingNavigationBottomInset)
            },
            onFloatingButtonPositionChange = { position ->
                updateAppState { it.copy(floatingButtonX = position.x, floatingButtonY = position.y) }
            },
            // On a tablet the navigation rail lists the tools; the phone gets them as a menu in the header.
            pinnedTools = if (isWideScreen) emptyList() else SkipiTool.defaultPinned,
            onOpenPinnedTool = { tool ->
                navigator.push(tool.route(activeTrafficConfigId = stateStore.state.value.activeTrafficConfigId))
            },
        )
    }

    homeDialogs.pendingServerDeletion?.let { server ->
        DeleteConfirmationDialog(
            show = true,
            title = stringResource(R.string.deletion_confirmation_delete_proxy_server),
            onDismissRequest = { homeDialogs = homeDialogs.copy(pendingServerDeletion = null) },
            onConfirm = {
                homeDialogs = homeDialogs.copy(pendingServerDeletion = null)
                deleteProxyServer(server)
            },
        )
    }
    homeDialogs.pendingSubscriptionDeletion?.let { group ->
        val isManual = group.builtIn || group.url.isBlank()
        DeleteConfirmationDialog(
            show = true,
            title = if (isManual) {
                stringResource(R.string.deletion_confirmation_delete_group)
            } else {
                stringResource(R.string.subscription_delete_group)
            },
            onDismissRequest = { homeDialogs = homeDialogs.copy(pendingSubscriptionDeletion = null) },
            onConfirm = {
                homeDialogs = homeDialogs.copy(pendingSubscriptionDeletion = null)
                deleteSubscriptionGroup(group)
                if (selectedGroupId == group.id) {
                    updateHomePresentation(
                        ProxyHomeAction.SelectGroup(DefaultSubscriptionGroupId.toString()),
                    )
                }
            },
        )
    }
    homeDialogs.pendingToolDeletion?.let { action ->
        DeleteConfirmationDialog(
            show = true,
            title = stringResource(action.deletionConfirmationTitleResId),
            onDismissRequest = { homeDialogs = homeDialogs.copy(pendingToolDeletion = null) },
            onConfirm = {
                homeDialogs = homeDialogs.copy(pendingToolDeletion = null)
                handleProxyServerListToolAction(
                    action = action,
                    groupState = groupStateForActions(),
                    selectedServer = stateStore.state.value.proxyServers.firstOrNull {
                        it.id == stateStore.state.value.selectedProxyServerId
                    },
                    proxyListState = proxyListState,
                    stateStore = stateStore,
                    updateAppState = updateAppState,
                    subscriptionFetcher = subscriptionFetcher,
                    proxyServiceUseCase = proxyServiceUseCase,
                    clipboard = clipboard,
                    tipNotifier = tipNotifier,
                    scope = scope,
                    backgroundScope = services.appScope,
                    messages = messages,
                    serviceOperationInProgress = serviceOperationInProgress,
                    runProxyServiceOperation = ::runProxyServiceOperation,
                    onTestProxyServerLatency = { targets, mode, template, single ->
                        testProxyServerLatency(targets, mode, template, single)
                    },
                )
            },
        )
    }
    homeDialogs.qrPayload?.let { (title, text) ->
        ProxyServerQrCodeDialog(
            title = title,
            text = text,
            onDismissRequest = { homeDialogs = homeDialogs.copy(qrPayload = null) },
        )
    }
    val isManualGroup = homeDialogs.creatingManualGroup || (editingSubscriptionGroup?.let { it.builtIn || it.url.isBlank() } ?: false)
    SubscriptionGroupEditorDialog(
        show = homeDialogs.creatingSubscriptionGroup || homeDialogs.creatingManualGroup || editingSubscriptionGroup != null,
        group = editingSubscriptionGroup,
        isManualGroup = isManualGroup,
        nextGroupId = maxOf(
            appState.nextSubscriptionGroupId,
            (proxyListState.subscriptionGroups.maxOfOrNull { it.id } ?: 0) + 1,
        ),
        onDismissRequest = {
            homeDialogs = homeDialogs.copy(editingSubscriptionGroupId = null)
            homeDialogs = homeDialogs.copy(creatingSubscriptionGroup = false)
            homeDialogs = homeDialogs.copy(creatingManualGroup = false)
        },
        onDismissFinished = {},
        onSave = { group, isNew ->
            val draft = group.toSubscriptionRecord()
            homeDialogs = homeDialogs.copy(editingSubscriptionGroupId = null)
            homeDialogs = homeDialogs.copy(creatingSubscriptionGroup = false)
            homeDialogs = homeDialogs.copy(creatingManualGroup = false)
            services.appScope.launch {
                try {
                    val result = services.sharedApplicationStore.subscriptionEditorController.save(
                        draft = draft,
                        isNew = isNew,
                        refreshWhenPreviouslyManual = editingSubscriptionGroup?.url.isNullOrBlank(),
                    )
                    val saved = result.savedSubscription
                    if (result.shouldStartRefresh && saved != null) {
                        updateSubscription(saved.id)
                    }
                } catch (failure: kotlinx.coroutines.CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    tipNotifier.showError(failure)
                }
            }
        },
        onDelete = { group ->
            homeDialogs = homeDialogs.copy(editingSubscriptionGroupId = null)
            homeDialogs = homeDialogs.copy(creatingSubscriptionGroup = false)
            homeDialogs = homeDialogs.copy(creatingManualGroup = false)
            deleteSubscriptionGroup(group)
            if (selectedGroupId == group.id) {
                updateHomePresentation(
                    ProxyHomeAction.SelectGroup(DefaultSubscriptionGroupId.toString()),
                )
            }
        },
        onInvalidUrl = {
            scope.launch { tipNotifier.show(invalidSubscriptionUrlMessage) }
        },
    )
    SelectGroupMemberDialog(
        show = homeDialogs.selectingGroupMemberForServer != null,
        groupServer = homeDialogs.selectingGroupMemberForServer,
        onDismissRequest = { homeDialogs = homeDialogs.copy(selectingGroupMemberForServer = null) },
        onSelectMember = { memberId ->
            val targetGroup = homeDialogs.selectingGroupMemberForServer ?: return@SelectGroupMemberDialog
            scope.launch {
                val actionResult = services.sharedApplicationStore.dispatchAndAwait(
                    SharedApplicationAction.UpdateProxyServers { current ->
                        current.map { record ->
                            val strategyGroup = record.server as? StrategyGroup
                            if (record.id == targetGroup.id && strategyGroup != null) {
                                record.copy(server = strategyGroup.copy(selectedMemberId = memberId))
                            } else {
                                record
                            }
                        }
                    },
                )
                if (actionResult.outcome is SharedApplicationActionOutcome.Completed && proxyRunning) {
                    runProxyServiceOperation {
                        val currentState = stateStore.state.value
                        val currentSelected = currentState.proxyServers.firstOrNull { it.id == currentState.selectedProxyServerId }
                        proxyServiceUseCase.restart(state = currentState, selectedServer = currentSelected)
                    }
                }
            }
        },
    )
}

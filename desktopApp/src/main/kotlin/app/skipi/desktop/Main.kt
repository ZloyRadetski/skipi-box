// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package app.skipi.desktop

import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isShiftPressed
import app.skipi.app.subscription.withSectionEdits
import app.skipi.ui.resources.desktop_home_clipboard_read_failed
import app.skipi.ui.resources.desktop_home_import_failed
import features.multilink.MultilinkSettings
import features.multilink.MultilinkSync
import app.skipi.ui.settings.rememberMultilinkStatus
import features.multilink.trayEntries
import utils.runCatchingCancellable
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isCtrlPressed
import app.skipi.ui.resources.desktop_active_group_server_changed
import app.skipi.ui.resources.desktop_group_member_change_failed
import app.skipi.ui.resources.desktop_group_member_save_failed
import app.skipi.ui.resources.desktop_groups_sync_failed
import app.skipi.ui.resources.desktop_reason_active_group_member_changed
import app.skipi.ui.resources.desktop_reason_active_profile_changed
import app.skipi.ui.resources.desktop_reason_active_server_changed
import app.skipi.ui.resources.desktop_reason_connection_settings_changed
import app.skipi.ui.resources.desktop_reason_restart_core
import app.skipi.ui.resources.desktop_restart_failed
import app.skipi.ui.resources.desktop_reason_subscription_updated
import app.skipi.ui.resources.desktop_reason_subscriptions_updated
import app.skipi.ui.resources.desktop_select_working_server_first
import app.skipi.ui.resources.desktop_server_added_to_list
import app.skipi.ui.resources.desktop_server_changed
import app.skipi.ui.resources.desktop_server_changes_save_failed
import app.skipi.ui.resources.desktop_server_deleted
import app.skipi.ui.resources.desktop_server_save_failed
import app.skipi.ui.resources.desktop_server_selected
import app.skipi.ui.resources.desktop_server_selection_save_failed
import app.skipi.ui.resources.desktop_servers_delete_failed
import app.skipi.ui.resources.desktop_settings_save_failed
import app.skipi.ui.resources.desktop_strategy_group_not_found
import app.skipi.ui.resources.desktop_subscription_delete_failed
import app.skipi.ui.resources.desktop_subscription_deleted
import app.skipi.ui.resources.desktop_subscription_refreshing
import app.skipi.ui.resources.desktop_subscription_update_failed
import app.skipi.ui.resources.desktop_subscriptions_update_failed
import app.skipi.ui.resources.desktop_system_proxy_reset
import app.skipi.ui.resources.desktop_system_proxy_reset_failed
import app.skipi.ui.resources.desktop_update_install_failed
import app.skipi.ui.resources.desktop_update_installer_opened
import app.skipi.ui.resources.desktop_wait_subscription_update_done
import app.skipi.ui.resources.subscriptions_refreshing
import features.subscription.DefaultSubscriptionUserAgent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import features.resources.resourceFileScope
import app.skipi.ui.resources.geo.GeoInstallBanner
import app.skipi.ui.resources.geo.GeoInstallItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import app.skipi.app.home.OutboundLabels
import app.skipi.app.home.ProxyHomeTunnelIp
import app.skipi.app.home.lookupHostAddress
import app.skipi.app.home.resolveTunnelIpWithServerFallback
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import app.skipi.app.server.ProxyServerEditApplyOutcome
import app.skipi.app.server.ProxyServerEditResult
import app.skipi.app.server.applyProxyServerEditResult
import app.skipi.app.server.toProxyServerCopyTarget
import app.skipi.app.home.toAndroidValue
import app.skipi.app.home.resolveProxyHomeLatencyTimeoutMillis
import app.skipi.app.home.resolveProxyHomeLatencyUrl
import app.skipi.app.proxy.deleteProxyServerRecords
import app.skipi.app.proxy.ProxyServerStopOutcome
import app.skipi.app.store.SharedApplicationAction
import app.skipi.app.store.SharedApplicationActionOutcome
import app.skipi.app.subscription.SubscriptionRefreshLoadRequest
import app.skipi.app.subscription.SubscriptionRefreshLoader
import app.skipi.ui.subscription.toSubscriptionRecord
import app.skipi.ui.home.formatSubscriptionInstallMessage
import app.skipi.ui.navigation.SkipiMainDestination
import app.skipi.ui.navigation.LocalNavigationReselectToken
import app.skipi.ui.navigation.SkipiSidebarInnerCorners
import app.skipi.ui.navigation.SkipiNavigationAction
import app.skipi.ui.navigation.SkipiTool
import app.skipi.ui.navigation.skipiToolActions
import androidx.compose.runtime.key
import app.skipi.ui.updater.SkipiAppUpdateBanner
import features.logs.CoreLogTailerPollingPolicy
import features.updater.AppUpdateDownloadStatus
import features.updater.bannerModel
import app.skipi.ui.navigation.SkipiExpressiveNavigationColors
import app.skipi.ui.theme.SkipiTheme
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.connection_status_connected
import app.skipi.ui.resources.connection_status_disconnected
import app.skipi.ui.resources.tray_connect
import app.skipi.ui.resources.settings_reset_tunnel_completed
import app.skipi.ui.resources.settings_reset_tunnel_failed
import app.skipi.ui.resources.tray_disconnect
import app.skipi.ui.resources.tray_exit
import app.skipi.ui.resources.tray_tun_disable
import app.skipi.ui.resources.tray_tun_enable
import app.skipi.ui.resources.tray_multilink_disable
import app.skipi.ui.resources.tray_multilink_enable
import app.skipi.ui.resources.settings_tun_mode_unavailable
import app.skipi.ui.resources.desktop_settings_admin_rights_failed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SettingsEthernet
import app.skipi.ui.resources.home_memory_kilobytes
import app.skipi.ui.resources.home_memory_megabytes
import app.skipi.ui.resources.ic_skipi_logo
import app.skipi.ui.resources.proxy_server_list_duplicates_deleted
import app.skipi.ui.resources.proxy_server_list_invalid_deleted
import app.skipi.ui.resources.proxy_server_list_no_duplicates
import app.skipi.ui.resources.proxy_server_list_no_invalid
import app.skipi.ui.resources.proxy_server_list_all_deleted
import app.skipi.ui.resources.proxy_server_list_no_servers_to_delete
import app.skipi.ui.resources.proxy_server_list_no_testable
import app.skipi.ui.resources.proxy_server_list_no_subscription_updates
import app.skipi.ui.resources.proxy_server_list_latency_done
import app.skipi.ui.resources.proxy_server_list_subscription_update_result
import app.skipi.ui.resources.proxy_server_list_subscription_update_result_with_failed
import app.skipi.ui.resources.subscription_install_existing_url
import app.skipi.ui.resources.resource_file_download_notification_cancelled
import app.skipi.ui.resources.resource_file_download_notification_failed
import app.skipi.ui.resources.settings_resource_file_updating
import app.skipi.ui.resources.settings_resource_files_updated
import app.skipi.ui.text.formatTemplate
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import app.skipi.app.proxy.ProxyServerRow
import app.skipi.app.proxy.resolveStrategyGroupMembers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import features.config.SkipiDeepLink
import androidx.compose.runtime.mutableStateListOf
import app.skipi.ui.resources.external_import_confirm_accept
import app.skipi.ui.resources.external_import_confirm_message
import app.skipi.ui.resources.external_import_confirm_title
import app.skipi.ui.resources.external_import_inline_content
import app.skipi.ui.resources.skipi_import_failed
import app.skipi.ui.resources.common_cancel
import app.skipi.ui.resources.desktop_import_changed_server
import features.config.confirmationTarget
import features.config.redactSkipiLinkForLog
import features.config.TrafficConfigResourceSettings
import app.skipi.app.home.ConnectionClock
import org.jetbrains.compose.resources.getString
import app.skipi.ui.resources.notification_vpn_disconnect_failed
import app.skipi.ui.resources.notification_vpn_connect_failed
import app.skipi.ui.resources.notification_vpn_disconnected
import app.skipi.ui.resources.desktop_external_control_blocked
import app.skipi.ui.resources.notification_vpn_connected
import features.config.parseSkipiDeepLinkOrNull
import features.config.toCustomThemes
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.MutableStateFlow
import features.proxy.server.model.Custom
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.connectionEndpointOrNull
import features.proxy.server.model.customXrayConfigMemberNames
import features.proxy.server.model.stripLeadingCountryFlag
import features.config.runtime.ActiveGeoResourceRefreshTrigger
import features.config.TrafficConfigState
import app.skipi.app.model.SubscriptionRecord
import features.resources.ResourceFileDownloadCancelledException
import app.skipi.app.config.toTrafficConfigState
import java.time.Duration

/** A page that fires links in a loop gets no more dialogs than this. */
private const val MaxPendingImportLinks = 8

fun main(args: Array<String>) {
    // Before the app starts its threads, so they share a few malloc arenas instead of making one each (Linux).
    limitMallocArenasAtStart()
    // Before the instance channel below opens the first local socket, which looks up a random generator.
    dropSecurityProvidersMissingFromRuntime()
    // The renderer is read when the first window is made, so the user's choice goes in before anything else.
    applyGraphicsAccelerationAtStart()
    val launch = parseDesktopLaunchArgs(args.toList())
    // An elevated relaunch starts while the instance that asked for it is still shutting down; claiming
    // the single-instance channel before it left would hand this start's request to that dying instance.
    launch.waitForPid?.let { pid ->
        runCatching { ProcessHandle.of(pid).ifPresent { it.onExit().get(15, java.util.concurrent.TimeUnit.SECONDS) } }
    }
    // A later start hands its links (or a request to show the window) to the running SKIPI and ends:
    // that is what a keyboard shortcut running `SKIPI skipi://toggle` relies on.
    val claim = runCatching {
        DesktopInstanceChannel.claimOrForward(
            DesktopInstanceChannel.defaultPath(),
            launch.links.ifEmpty { listOf("skipi://open") },
        )
    }
    if (claim.isSuccess && claim.getOrNull() == null) {
        DesktopLogger.flush()
        endShortLivedInstance()
    }
    claim.exceptionOrNull()?.let { error ->
        DesktopLogger.error("Instance", "Single-instance channel unavailable; links from other starts are ignored", error)
    }
    val instance = claim.getOrNull()
    Thread { removeLegacyClassArchive(System.getenv("LOCALAPPDATA"), isWindowsHost()) }.apply { isDaemon = true }.start()
    val incomingLinks = Channel<String>(Channel.UNLIMITED)
    launch.links.forEach { link -> incomingLinks.trySend(link) }
    instance?.listen { link -> incomingLinks.trySend(link) }
    listenForOpenedLinks { link -> incomingLinks.trySend(link) }
    instance?.let { channel -> Runtime.getRuntime().addShutdownHook(Thread { channel.close() }) }
    // Read once: the three start-up steps below share the same file read and the same elevation query.
    val startupSettings = DesktopSettingsLibraries.loadDefault().getOrNull()
    val elevated = if (isWindowsHost()) isWindowsElevated() else false
    if (relaunchElevatedForSavedTunMode(args.toList(), launch, startupSettings, elevated)) {
        DesktopLogger.flush()
        endShortLivedInstance()
    }
    registerUrlSchemeAtStart()
    moveAutostartToElevatedTask(startupSettings, elevated)
    healAutostartAtStart(startupSettings)
    runDesktopApplication(
        hidden = launch.hidden,
        incomingLinks = incomingLinks,
        initialSettings = startupSettings,
        connectRequested = launch.connect,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
private fun runDesktopApplication(
    hidden: Boolean,
    incomingLinks: Channel<String>,
    initialSettings: DesktopAppSettings? = null,
    connectRequested: Boolean = false,
) = application {
    remember { features.logs.AppLog.install(DesktopAppLogSink) }
    val coreController = remember { DesktopCoreController() }
    // DEBUG ONLY: see the banner in DesktopMemoryTrace.kt; DesktopMemoryTraceEnabled must be false in a release.
    if (DesktopMemoryTraceEnabled) {
        LaunchedEffect(coreController) {
            runDesktopMemoryTrace(
                DesktopMemoryTrace(
                    desktopMemoryTraceFile(),
                    desktopMemoryTraceSections { coreController.readMemoryStats().getOrThrow() },
                    now = { java.time.LocalDateTime.now().toString() },
                ),
            )
        }
    }
    val desktopTunHost = remember(coreController) { DesktopTunHost.forCore(coreController) }
    val systemProxyManager = remember(coreController) { DesktopSystemProxyManagers.create(coreController) }
    remember(coreController, desktopTunHost, systemProxyManager) {
        DesktopTeardownHook(
            hasWorkToDo = { coreController.nativeLoaded },
            releaseSystemProxy = { systemProxyManager.release() },
            stopTun = { desktopTunHost.stopPreparedTun() },
            stopCore = { coreController.forceStop() },
        ).also(DesktopTeardownHook::install)
    }
    var desktopSettings by remember {
        mutableStateOf(
            (initialSettings ?: DesktopSettingsLibraries.loadDefault().orEmptyKeepingUnreadable(DesktopSettingsLibraries.defaultPath()) { DesktopAppSettings() })
                .also { loaded -> applyDesktopStartupLanguage(loaded) },
        )
    }
    // Every write of settings.json goes through here: off the UI thread, one at a time, always with the live settings.
    val settingsStore = remember { DesktopSettingsStore(desktopSettings, DesktopSettingsLibraries::saveDefault) }
    // Load the Core library while the window opens instead of during the first Connect, when that connect comes by itself.
    LaunchedEffect(coreController) {
        if (!shouldPreloadCoreAtStart(desktopSettings, connectRequested)) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            coreController.preload().onFailure { error ->
                DesktopLogger.info("CoreController", "Core preload skipped: ${error.message}")
            }
        }
    }
    val tunnel = remember {
        DesktopTunnelSession(
            coreController = coreController,
            systemProxyManager = systemProxyManager,
            readUseSystemProxy = { desktopSettings.useSystemProxy },
        )
    }
    val windowState = remember { WindowState(size = DpSize(DesktopInitialWindowWidth.dp, DesktopInitialWindowHeight.dp), isMinimized = hidden) }
    val escapeHandler = remember { DesktopEscapeHandler() }
    val settingsSearch = remember { app.skipi.ui.settings.search.SettingsSearchController() }
    // Escape and the mouse's back button go to the newest screen that shows a back arrow, then to a page that
    // registered with the escape handler.
    val backActions = remember { app.skipi.ui.components.BackActions() }
    val goBack: () -> Boolean = { backActions.invokeNewest() || escapeHandler.onEscape() }
    // The start of the connection lives here, above every screen: Home is rebuilt on each visit.
    val connectionClock = remember { ConnectionClock() }
    var backgroundConnected by remember { mutableStateOf(false) }
    // A StatusNotifier tray (most Linux panels) is opened before the window so a hidden start knows whether it has
    // somewhere to hide; AWT's tray covers desktops with only the old XEmbed one.
    val trayActions = remember { DesktopTrayActions() }
    val statusNotifier = remember { desktopStatusNotifierOrNull(trayActions) }
    DisposableEffect(statusNotifier) { onDispose { statusNotifier?.close() } }
    // The D-Bus handshake blocks, so the tray connects off the UI thread. Until it has answered, a tray is assumed:
    // a hidden start must not show the window only because the handshake is still running.
    var statusNotifierStarting by remember { mutableStateOf(statusNotifier != null) }
    LaunchedEffect(statusNotifier) {
        val notifier = statusNotifier ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            notifier.start(DesktopStatusNotifierState(tooltip = "SKIPI", menu = emptyList(), icons = emptyList()))
        }
        statusNotifierStarting = false
    }
    val statusNotifierShown by (statusNotifier?.registered ?: remember { MutableStateFlow(false) }).collectAsState()
    val trayAvailable = statusNotifierShown || androidx.compose.ui.window.isTraySupported
    // With the background choice the window, and the GPU and UI memory it holds, exists only while it is shown.
    var pendingThemeLink by remember { mutableStateOf<features.config.CustomThemeShare?>(null) }
    // Links that add a subscription, server or config, shown one at a time until each is approved or declined.
    val pendingImportLinks = remember { mutableStateListOf<SkipiDeepLink>() }
    val approvedImportLinks = remember { Channel<SkipiDeepLink>(Channel.UNLIMITED) }
    var windowShown by remember {
        mutableStateOf(
            desktopWindowShownAtStart(hidden, desktopSettings.closeToBackground && (trayAvailable || statusNotifierStarting)),
        )
    }
    // A window hidden to the tray would be lost if the tray went away (the panel quit): bring it back.
    LaunchedEffect(trayAvailable, statusNotifierStarting) {
        // The notifier's own value: the collected state may still lag right after the start.
        val available = statusNotifier?.registered?.value == true || androidx.compose.ui.window.isTraySupported
        if (!statusNotifierStarting && !available) windowShown = true
    }
    // The working set (what Task Manager counts) is handed back once the start has settled and while the window sits
    // in the background; a focused window is left alone.
    var windowFocused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (desktopTrimsWorkingSet()) {
            runDesktopWorkingSetTrim(isFocused = { windowShown && !windowState.isMinimized && windowFocused })
        }
    }
    // A full collection pauses the interface, so after the start it waits until the window is hidden or minimized.
    LaunchedEffect(Unit) {
        runDesktopHeapTrim(isInBackground = { !windowShown || windowState.isMinimized })
    }
    // Skia's native memory waits for the collector; after a burst of drawing one collection runs once input pauses.
    val lastInputAt = remember { java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis()) }
    DisposableEffect(Unit) {
        val listener = java.awt.event.AWTEventListener { lastInputAt.set(System.currentTimeMillis()) }
        val toolkit = java.awt.Toolkit.getDefaultToolkit()
        toolkit.addAWTEventListener(
            listener,
            java.awt.AWTEvent.MOUSE_EVENT_MASK or java.awt.AWTEvent.MOUSE_MOTION_EVENT_MASK or
                java.awt.AWTEvent.MOUSE_WHEEL_EVENT_MASK or java.awt.AWTEvent.KEY_EVENT_MASK or
                java.awt.AWTEvent.COMPONENT_EVENT_MASK,
        )
        onDispose { toolkit.removeAWTEventListener(listener) }
    }
    LaunchedEffect(Unit) {
        runCatching { applyDesktopSkiaCacheLimits() }
        runDesktopNativeMemorySettle(
            readPrivateBytes = ::desktopPrivateBytes,
            lastInputAtMillis = lastInputAt::get,
            settle = ::settleDesktopNativeMemory,
            release = { withContext(Dispatchers.IO) { releaseFreeNativeMemory() } },
            isHidden = { !windowShown || windowState.isMinimized },
            awaitShown = { snapshotFlow { windowShown && !windowState.isMinimized }.first { it } },
        )
    }
    // The system's animation setting, read again whenever the window comes to the front.
    var systemAnimations by remember { mutableStateOf(true) }
    LaunchedEffect(windowFocused) {
        if (windowFocused) systemAnimations = withContext(Dispatchers.IO) { desktopSystemAnimationsEnabled() }
    }
    var shownWindow by remember { mutableStateOf<java.awt.Window?>(null) }
    // State and background work below outlive the window. Strings resolve through LocalDensity, which only a window
    // provides; strings do not depend on it, so a plain one lets them resolve while no window exists.
    CompositionLocalProvider(LocalDensity provides Density(1f)) {
                val subscriptionScope = rememberCoroutineScope()
                /** Writes the settings as they are when the write runs; the caller has already applied its change. */
                fun saveSettings(onFailure: (Throwable) -> Unit = {}) {
                    subscriptionScope.launch { settingsStore.update { desktopSettings }.onFailure(onFailure) }
                }
                // Library writes started by a click: off the UI thread, in the order of the clicks.
                val libraryWrites = remember { Dispatchers.IO.limitedParallelism(1) }
                val duplicatesDeletedTemplate = stringResource(Res.string.proxy_server_list_duplicates_deleted)
                val noDuplicatesMessage = stringResource(Res.string.proxy_server_list_no_duplicates)
                val invalidDeletedTemplate = stringResource(Res.string.proxy_server_list_invalid_deleted)
                val noInvalidMessage = stringResource(Res.string.proxy_server_list_no_invalid)
                val allDeletedTemplate = stringResource(Res.string.proxy_server_list_all_deleted)
                val noServersToDeleteMessage = stringResource(Res.string.proxy_server_list_no_servers_to_delete)
                val noTestableServersMessage = stringResource(Res.string.proxy_server_list_no_testable)
                val latencyDoneTemplate = stringResource(Res.string.proxy_server_list_latency_done)
                val noSubscriptionUpdatesMessage = stringResource(Res.string.proxy_server_list_no_subscription_updates)
                val subscriptionRefreshSuccessTemplate =
                    stringResource(Res.string.proxy_server_list_subscription_update_result)
                val subscriptionRefreshFailedTemplate =
                    stringResource(Res.string.proxy_server_list_subscription_update_result_with_failed)
                val subscriptionInstallExistingUrlTemplate =
                    stringResource(Res.string.subscription_install_existing_url)
                val resourceUpdatingTemplate = stringResource(Res.string.settings_resource_file_updating)
                val resourceUpdatedMessage = stringResource(Res.string.settings_resource_files_updated)
                val resourceCancelledMessage = stringResource(Res.string.resource_file_download_notification_cancelled)
                val resourceFailureTemplate = stringResource(
                    Res.string.resource_file_download_notification_failed,
                    "{message}",
                )
                val subscriptionFetcher = remember { DesktopSubscriptionFetcher() }
                val subscriptionPayloadParsers = remember {
                    listOf(DesktopMihomoPayloadImporter.subscriptionPayloadParser())
                }
                var configLibrary by remember { mutableStateOf(DesktopConfigLibraries.loadDefault().orEmptyKeepingUnreadable(DesktopConfigLibraries.defaultPath()) { DesktopConfigLibrary() }) }
                var serverLink by remember { mutableStateOf("") }
                val subscriptionUi = remember { DesktopSubscriptionUiState() }
                var subscriptionLibrary by remember {
                    mutableStateOf(DesktopSubscriptionLibraries.loadDefault().orEmptyKeepingUnreadable(DesktopSubscriptionLibraries.defaultPath()) { DesktopSubscriptionLibrary() })
                }
                var currentSection by remember { mutableStateOf(SkipiMainDestination.Proxy) }
                // A tap on the item of the section that is already open: the page goes to its top or its start.
                val reselectTokens = remember { mutableStateMapOf<SkipiMainDestination, Int>() }
                // The settings page a pinned tool opens on; the counter makes Settings start over on it even when it is already open.
                var settingsStart by remember { mutableStateOf(DesktopSettingsDestination.Overview) }
                var settingsOpenCount by remember { mutableStateOf(0) }
                // Same for the Configs screen: a pinned tool can open it straight on the rules of the selected profile.
                var configsStartOnRules by remember { mutableStateOf(false) }
                var configsOpenCount by remember { mutableStateOf(0) }
                val selectSection: (SkipiMainDestination) -> Unit = { destination ->
                    if (destination == currentSection) {
                        reselectTokens[destination] = (reselectTokens[destination] ?: 0) + 1
                    } else {
                        settingsStart = DesktopSettingsDestination.Overview
                        configsStartOnRules = false
                        currentSection = destination
                    }
                }
                val openTool: (SkipiTool) -> Unit = { tool ->
                    when (val target = tool.desktopTarget()) {
                        is DesktopToolTarget.SettingsPage -> {
                            settingsStart = target.destination
                            settingsOpenCount++
                            currentSection = SkipiMainDestination.Settings
                        }

                        DesktopToolTarget.SelectedProfileRules -> {
                            configsStartOnRules = true
                            configsOpenCount++
                            currentSection = SkipiMainDestination.Configs
                        }
                    }
                }
                var serverLibrary by remember {
                    mutableStateOf(DesktopServerLibraries.loadDefault().orEmptyKeepingUnreadable(DesktopServerLibraries.defaultPath()) { DesktopServerLibrary() })
                }
                // The first frame does not wait for the servers to be decoded; connect and automation read the raw library.
                val serversDecoded = rememberDesktopServersDecoded(serverLibrary)
                val proxyServerRepository = rememberDesktopServerRepository(
                    serversDecoded = serversDecoded,
                    readLibrary = { serverLibrary },
                    saveLibrary = DesktopServerLibraries::saveDefault,
                    publishLibrary = { serverLibrary = it },
                )
                val configProxyGroupReconciler = remember(proxyServerRepository) {
                    DesktopTrafficConfigProxyGroupReconciler(
                        serverRepository = proxyServerRepository,
                        readConfigLibrary = { configLibrary },
                        stripLeadingCountryFlag = { value -> value.stripLeadingCountryFlag() },
                    )
                }
                var serverLibraryMessage by remember { mutableStateOf("") }
                val notices = remember { DesktopNotices() }
                DesktopFailureNotices(notices, { tunnel.coreMessage }, { subscriptionUi.message }, { serverLibraryMessage })
                val latencyTester = remember(coreController) {
                    DesktopServerLatencyTester(connector = DesktopCoreTcpConnector(coreController::measureTcpDelay))
                }
                // HTTP ping mode measures a server over its real transport; TCP mode connects to its port.
                val httpLatencyTester = remember(coreController) {
                    DesktopHttpLatencyTester(
                        measure = { config, url, amneziaWg -> coreController.measureOutboundDelay(config, url, amneziaWg) },
                    )
                }
                val latencyStore = remember { DesktopLatencyStore(DesktopSettingsLibraries.defaultPath().parent) }
                val lastGroupStore = remember { DesktopLastGroupStore(DesktopSettingsLibraries.defaultPath().parent) }
                // A bulk ping publishes a new map every ~150 ms. It is read through this State by the pages that show it,
                // never in this function's body: a read here recomposed the whole app (all three pages) on every batch.
                val latencyByServerIdState = remember { mutableStateOf(latencyStore.load()) }
                var latencyByServerId by latencyByServerIdState
                // Written a moment after the last change, so a mass ping is one write, not one per server; the map just
                // loaded is not written back at start.
                LaunchedEffect(latencyStore) {
                    snapshotFlow { latencyByServerIdState.value }.drop(1).collectLatest { snapshot ->
                        delay(1_500)
                        withContext(Dispatchers.IO) { latencyStore.save(snapshot) }
                    }
                }
                var testingServerIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
                var connectionTestingServerIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
                var pingingSubscriptionIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
                val desktopHomeLatencyJobOwner = remember { DesktopProxyHomeLatencyJobOwner() }
                val resourceFileFeedback = remember { MutableStateFlow("") }
                val resourceFileStatusMessage by resourceFileFeedback.collectAsState()
                LaunchedEffect(tunnel.coreState.isRunning) { backgroundConnected = tunnel.coreState.isRunning }
                val desktopMultilink = remember(coreController) {
                    MultilinkSync(apply = coreController::applyMultilink, readStatus = coreController::multilinkStatus)
                }
                // The tray menu shows the links too: opening it asks once more while the window is out of sight.
                var trayMenuOpens by remember { mutableStateOf(0) }
                val multilinkStatus by rememberMultilinkStatus(
                    multilink = desktopMultilink,
                    settings = desktopSettings.multilink,
                    tunnelRunning = tunnel.coreState.isRunning,
                    visible = windowShown && !windowState.isMinimized,
                    refresh = trayMenuOpens,
                    onError = { error -> tunnel.coreMessage = error.message.orEmpty() },
                )
                val localProxyReadiness = remember { DesktopLocalProxyReadiness() }
                val desktopLocalProxyRuntime = remember { DesktopLocalProxyRuntime() }
                val desktopCoreLogs = remember { DesktopCoreLogs() }
                LaunchedEffect(desktopCoreLogs) {
                    withContext(Dispatchers.IO) { desktopCoreLogs.restore(desktopSettings.logRetentionDays, desktopSettings.enableAccessLog) }
                }
                // Retention also applies while the app keeps running, not only at start and on a settings save.
                LaunchedEffect(desktopCoreLogs) {
                    features.logs.runLogRetention(
                        repositories = listOf(desktopCoreLogs.core, desktopCoreLogs.access),
                        retentionDays = { desktopSettings.logRetentionDays },
                    )
                }
                val desktopDiagnostics = remember {
                    DesktopDiagnostics(
                        activeOptions = { desktopLocalProxyRuntime.activeOptions(tunnel.coreState.isRunning) },
                    )
                }
                DisposableEffect(desktopDiagnostics) { onDispose { desktopDiagnostics.close() } }
                // The servers the home screen shows, kept for the site checker's pages in the settings.
                var checkerCatalog by remember { mutableStateOf(DesktopCheckerCatalog()) }
                val settingsForChecker by rememberUpdatedState(desktopSettings)
                val desktopChecker = remember(coreController, httpLatencyTester) {
                    DesktopChecker(
                        activeOptions = { desktopLocalProxyRuntime.activeOptions(tunnel.coreState.isRunning) },
                        tunMode = { settingsForChecker.enableTunMode },
                        coreConnect = coreController::measureTcpDelay,
                        // A server is asked like an HTTP ping, with the service's address in place of the ping URL.
                        serverProbe = app.skipi.app.tools.checker.ServerUrlProbe { serverId, url ->
                            val server = proxyServerRepository.servers.value.firstOrNull { it.id == serverId }?.server
                            if (server == null || server is StrategyGroup) {
                                null
                            } else {
                                val timeout = resolveProxyHomeLatencyTimeoutMillis(settingsForChecker.subscriptionPingTimeoutMillis)
                                (httpLatencyTester.test(server, url, timeout) as? DesktopServerLatencyResult.Success)?.milliseconds
                            }
                        },
                        connectivityUrl = { resolveProxyHomeLatencyUrl(settingsForChecker.subscriptionPingUrl) },
                        directory = DesktopSettingsLibraries.defaultPath().parent.resolve("checker").toFile(),
                    )
                }
                DisposableEffect(desktopChecker) { onDispose { desktopChecker.close() } }
                val settingsForConnectionProbe by rememberUpdatedState(desktopSettings)
                val connectionLatencyTest = remember(desktopDiagnostics, subscriptionScope) {
                    DesktopConnectionLatencyTest(
                        scope = subscriptionScope,
                        measure = {
                            desktopDiagnostics.measureConnectionLatency(
                                url = resolveProxyHomeLatencyUrl(settingsForConnectionProbe.subscriptionPingUrl),
                                timeoutMillis = resolveProxyHomeLatencyTimeoutMillis(
                                    settingsForConnectionProbe.subscriptionPingTimeoutMillis,
                                ).toLong(),
                            )
                        },
                        readTestingServerIds = { connectionTestingServerIds },
                        publishTestingServerIds = { connectionTestingServerIds = it },
                        readLatencyByServerId = { latencyByServerId },
                        publishLatencyByServerId = { latencyByServerId = it },
                    )
                }
                val desktopProfileResourceFiles = remember { DesktopProfileResourceFiles() }
                // The core's own heap, not the whole process: the JVM and the UI share it.
                val tunnelMemoryShown = tunnel.coreState.isRunning && desktopSettings.showTunnelMemory && windowShown && !windowState.isMinimized
                val tunnelMemoryKb by produceState(0L, tunnelMemoryShown) {
                    value = 0L
                    if (!tunnelMemoryShown) return@produceState
                    while (true) {
                        value = withContext(Dispatchers.IO) { readDesktopTunnelMemoryKb(coreController::readMemoryStats) }
                        delay(3_000)
                    }
                }
                val tunnelMemoryText = if (tunnelMemoryKb > 0L) {
                    val megabytes = tunnelMemoryKb / 1_024.0
                    if (tunnelMemoryKb >= 1_024L) {
                        stringResource(Res.string.home_memory_megabytes, String.format(java.util.Locale.ROOT, "%.1f", megabytes))
                    } else {
                        stringResource(Res.string.home_memory_kilobytes, tunnelMemoryKb.toString())
                    }
                } else null
                // Re-resolved when the tunnel (re)starts or another server becomes active; off while the tile is off.
                val tunnelIp by produceState<ProxyHomeTunnelIp?>(
                    initialValue = null,
                    tunnel.coreState.isRunning,
                    desktopSettings.showTunnelIp,
                    serverLibrary.selectedServerId,
                ) {
                    value = null
                    if (!tunnel.coreState.isRunning || !desktopSettings.showTunnelIp) return@produceState
                    // The tile shows the config's server address (a domain resolved) until the public one is known.
                    val serverHost = serverLibrary.servers.firstOrNull { it.id == serverLibrary.selectedServerId }
                        ?.decode()?.getOrNull()?.connectionEndpointOrNull()?.host
                    resolveTunnelIpWithServerFallback(
                        serverHost = serverHost,
                        lookupHost = ::lookupHostAddress,
                        publish = { value = it },
                        fetch = { desktopDiagnostics.fetchIpInfo() },
                    )
                }

                val appUpdateScope = rememberCoroutineScope()
                val appUpdater = remember {
                    val checker = DesktopAppUpdateChecker()
                    val downloader = DesktopUpdateDownloader()
                    DesktopAppUpdater(
                        scope = appUpdateScope,
                        updatesRoot = desktopUpdatesDirectory(),
                        checkRelease = { channel, pkg -> checker.check(channel, pkg) },
                        downloadFile = downloader::download,
                    )
                }
                val appUpdateState by appUpdater.state.collectAsState()
                suspend fun checkForAppUpdate(): DesktopAppUpdateCheck = appUpdater.check(desktopSettings.appUpdateChannel)
                // An offer found on another channel is not valid on this one (a pre-release after leaving Nightly).
                LaunchedEffect(desktopSettings.appUpdateChannel) {
                    appUpdater.reset()
                }
                // The network work of a start waits until the window has been up for a while.
                val startupSettled by rememberDesktopStartupSettled()
                LaunchedEffect(desktopSettings.autoCheckAppUpdates, desktopSettings.appUpdateChannel, startupSettled) {
                    if (startupSettled && desktopSettings.autoCheckAppUpdates) checkForAppUpdate()
                }
                fun runAppUpdateAction() {
                    val update = appUpdateState.availableUpdate ?: return
                    when {
                        !update.canDownload -> browseReleasePage(update.downloadUrl, onMessage = { tunnel.coreMessage = it })
                        appUpdateState.status == AppUpdateDownloadStatus.READY_TO_INSTALL -> appUpdateScope.launch {
                            when (val result = appUpdater.install(prepareExit = { tunnel.stopForBackup() })) {
                                // The tunnel is stopped before the helper starts (a failed stop aborts the update); the helper waits for this process to end.
                                DesktopUpdateInstallResult.Restarting -> tunnel.closeRequested = true
                                DesktopUpdateInstallResult.HandedOver ->
                                    tunnel.coreMessage = desktopText(Res.string.desktop_update_installer_opened)
                                is DesktopUpdateInstallResult.Failed ->
                                    tunnel.coreMessage = desktopText(Res.string.desktop_update_install_failed, result.message)
                            }
                        }
                        else -> appUpdater.download()
                    }
                }

                val stopSelectedSubscriptionServer = remember { DesktopSubscriptionServerStopAction() }
                val desktopSharedApplication = remember {
                    val settingsRepository = DesktopSettingsRepository(
                        readSettings = { desktopSettings },
                        saveSettings = settingsStore::write,
                        publishSettings = { desktopSettings = it },
                        readServers = { serverLibrary },
                        saveServers = DesktopServerLibraries::saveDefault,
                        publishServers = { serverLibrary = it },
                        readConfigs = { configLibrary },
                        saveConfigs = DesktopConfigLibraries::saveDefault,
                        publishConfigs = { configLibrary = it },
                    )
                    val subscriptionServerRemovalAdapter = DesktopSubscriptionServerRemovalAdapter(
                        readLibrary = { serverLibrary },
                        proxyServerRepository = proxyServerRepository,
                        isTunnelRunning = { tunnel.coreState.isRunning },
                        stopSelectedServer = { stopSelectedSubscriptionServer.run() },
                    )
                    val subscriptionRepository = DesktopSubscriptionRepository(
                        initialLibrary = subscriptionLibrary,
                        readLibrary = { subscriptionLibrary },
                        saveLibrary = DesktopSubscriptionLibraries::saveDefault,
                        publishLibrary = { subscriptionLibrary = it },
                        removeLinkedServers = subscriptionServerRemovalAdapter::remove,
                    )
                    val trafficConfigRepository = DesktopTrafficConfigRepository(
                        initialLibrary = configLibrary,
                        readLibrary = { configLibrary },
                        saveLibrary = DesktopConfigLibraries::saveDefault,
                        publishLibrary = { configLibrary = it },
                        reconcileProxyGroups = configProxyGroupReconciler::reconcile,
                        resourceUserAgentFallback = desktopResourceProfileFallbackUserAgent(),
                    )
                    val runtimeRepository = DesktopRuntimeStateRepository {
                        desktopRuntimeState(
                            coreState = tunnel.coreState,
                            latencyByServerId = latencyByServerId,
                            testingServerIds = testingServerIds,
                            refreshingSubscriptionIds = subscriptionUi.refreshingIds,
                            message = tunnel.coreMessage.ifBlank { subscriptionUi.message },
                            isMessageError = tunnel.coreMessage.isNotBlank(),
                        )
                    }
                    val routingRepository = DesktopRoutingRepository(
                        initialSettings = desktopSettings,
                        readSettings = { desktopSettings },
                        saveSettings = settingsStore::write,
                        publishSettings = { desktopSettings = it },
                    )
                    createDesktopSharedApplication(
                        scope = subscriptionScope,
                        settings = settingsRepository,
                        proxyServers = proxyServerRepository,
                        subscriptions = subscriptionRepository,
                        trafficConfigs = trafficConfigRepository,
                        runtime = runtimeRepository,
                        routing = routingRepository,
                    )
                }
                val routeProxyServers by desktopSharedApplication.proxyServers.servers.collectAsState()
                val routeSubscriptionCatalog by desktopSharedApplication.subscriptions.catalog.collectAsState()
                val desktopSubscriptionRefreshOperation = remember(
                    desktopSharedApplication,
                    proxyServerRepository,
                    subscriptionFetcher,
                    subscriptionPayloadParsers,
                ) {
                    DesktopSubscriptionRefreshOperation(
                        subscriptionRepository = desktopSharedApplication.subscriptions,
                        proxyServerRepository = proxyServerRepository,
                        readConfigs = { configLibrary },
                        saveConfigs = DesktopConfigLibraries::saveDefault,
                        publishConfigs = { configLibrary = it },
                        readLatencyByServerId = { latencyByServerId },
                        publishLatencyByServerId = { latencyByServerId = it },
                        fetchResponse = { url, userAgent, options ->
                            subscriptionFetcher.fetchSubscriptionRefreshResponse(
                                url = url,
                                storedUserAgent = userAgent,
                                options = options,
                            )
                        },
                        parsers = subscriptionPayloadParsers,
                        refreshedAtMillis = { System.currentTimeMillis() },
                        fetchAutomaticResource = { url, userAgent, options ->
                            subscriptionFetcher.fetchSubscriptionRefreshResponse(
                                url = url,
                                storedUserAgent = userAgent,
                                options = options,
                                automaticResourceUrl = true,
                            )
                        },
                    )
                }
                val desktopSubscriptionRefreshBatchRunner = remember(
                    desktopSharedApplication,
                    subscriptionFetcher,
                    desktopSubscriptionRefreshOperation,
                ) {
                    lateinit var runner: DesktopSubscriptionRefreshBatchRunner<DesktopSubscriptionRefreshFetchOptions>
                    runner = DesktopSubscriptionRefreshBatchRunner(
                        captureRequests = {
                            val settings = desktopSettings
                            val proxyRunning = tunnel.coreState.isRunning
                            val subscriptions = desktopSharedApplication.subscriptions.catalog.value.subscriptions
                            // The options carry the device identity, which starts a system program the first time.
                            withContext(Dispatchers.IO) {
                                subscriptions.map { subscription ->
                                    SubscriptionRefreshLoadRequest(
                                        subscription = subscription,
                                        fetchOptions = desktopLocalProxyRuntime.subscriptionFetchOptions(
                                            settings = settings,
                                            subscription = subscription,
                                            coreRunning = proxyRunning,
                                        ),
                                    )
                                }
                            }
                        },
                        loader = SubscriptionRefreshLoader { request ->
                            desktopSubscriptionRefreshOperation.load(request)
                        },
                        refreshedAtMillis = { System.currentTimeMillis() },
                        subscriptionRepository = desktopSharedApplication.subscriptions,
                        proxyServerRepository = proxyServerRepository,
                        readConfigs = { configLibrary },
                        saveConfigs = DesktopConfigLibraries::saveDefault,
                        publishConfigs = { configLibrary = it },
                        readLatencyByServerId = { latencyByServerId },
                        publishLatencyByServerId = { latencyByServerId = it },
                        onCommittedLibrariesChanged = {
                            val coreIsRunning = tunnel.coreState.isRunning
                            val selectionChanged = shouldReconnectAfterSubscriptionRefresh(
                                coreIsRunning = coreIsRunning,
                                previousSelectedServerId = runner.previousSelectedServerId,
                                currentSelectedServerId = runner.currentSelectedServerId,
                            )
                            if (selectionChanged) {
                                tunnel.requestReconnect(desktopText(Res.string.desktop_reason_subscriptions_updated))
                            }
                        },
                    )
                    runner
                }
                LaunchedEffect(desktopSubscriptionRefreshBatchRunner) {
                    desktopSubscriptionRefreshBatchRunner.progress.collect { progress ->
                        subscriptionUi.batchRefreshingIds = progress.refreshingSubscriptionIds
                    }
                }

                suspend fun <T> runInSubscriptionScope(block: suspend () -> T): T =
                    subscriptionScope.async { block() }.await()

                val automationServers = remember(serverLibrary) { lazy { desktopNetworkAutomationServers(serverLibrary) } }
                LaunchedEffect(desktopSettings) {
                    desktopSharedApplication.settings.refresh()
                    desktopSharedApplication.routing.refresh()
                }
                LaunchedEffect(subscriptionLibrary) {
                    desktopSharedApplication.subscriptions.refresh(subscriptionLibrary)
                }
                LaunchedEffect(configLibrary) {
                    desktopSharedApplication.trafficConfigs.refresh(configLibrary)
                }
                LaunchedEffect(
                    desktopSettings,
                    serverLibrary,
                    configLibrary,
                    subscriptionLibrary,
                    tunnel.coreState,
                    testingServerIds,
                    subscriptionUi.updateInProgress,
                    subscriptionUi.refreshingId,
                    subscriptionUi.batchRefreshingIds,
                    tunnel.coreMessage,
                    subscriptionUi.message,
                ) {
                    desktopSharedApplication.runtime.refresh()
                }

                LaunchedEffect(desktopSharedApplication) {
                    snapshotFlow { latencyByServerIdState.value }.drop(1).collect {
                        desktopSharedApplication.runtime.refresh()
                    }
                }

                LaunchedEffect(tunnel) { tunnel.recoverSystemProxy() }
                val outboundLabels = remember(automationServers, serverLibrary.selectedServerId) {
                    val selectedServerId = serverLibrary.selectedServerId
                    lazy {
                        OutboundLabels(
                            serverNames = automationServers.value.associate { server -> server.id to server.name },
                            selectedName = automationServers.value.firstOrNull { server -> server.id == selectedServerId }?.name,
                            memberNames = (serverLibrary.servers.firstOrNull { it.id == selectedServerId }?.decode()?.getOrNull() as? Custom)
                                ?.let { server -> customXrayConfigMemberNames(server.configJson) }.orEmpty(),
                        )
                    }
                }
                val latestOutboundLabels by rememberUpdatedState(outboundLabels)
                val desktopConnectionLog = remember(coreController) {
                    DesktopConnectionLog(
                        read = coreController::readConnectionLog,
                        readMessages = DesktopAppLogFeed::after,
                        labels = { latestOutboundLabels.value },
                    )
                }
                SideEffect { desktopConnectionLog.logLevel = desktopSettings.coreLogLevel }
                LaunchedEffect(desktopSettings.showConnectionLog) {
                    coreController.setConnectionLogEnabled(desktopSettings.showConnectionLog)
                }
                // Fast only while the Home log is in front of someone and Core has something to say.
                val connectionLogPace = {
                    connectionLogPollMillis(
                        homeSelected = currentSection == SkipiMainDestination.Proxy,
                        windowInUse = windowShown && !windowState.isMinimized && windowFocused,
                        coreActive = tunnel.coreState.isRunning || (tunnel.operationInProgress && tunnel.desiredRunning),
                    )
                }
                val connectionLogVisible = desktopSettings.showConnectionLog && connectionLogPace() == ConnectionLogPollMillis
                DisposableEffect(connectionLogVisible) {
                    // The Home log is a visible viewer of what the tailers read; otherwise they keep their slow pace.
                    val viewerLease = if (connectionLogVisible) CoreLogTailerPollingPolicy.acquireViewer() else null
                    onDispose { viewerLease?.close() }
                }
                LaunchedEffect(desktopSettings.showConnectionLog, tunnel.coreState.sessionId) {
                    desktopConnectionLog.follow(
                        enabled = desktopSettings.showConnectionLog,
                        coreRunning = { tunnel.coreState.isRunning },
                        intervalMillis = connectionLogPace,
                        awaitFasterPace = { snapshotFlow(connectionLogPace).first { it == ConnectionLogPollMillis } },
                    )
                }
                val localProxyOptions = remember(desktopSettings) {
                    desktopSettings.toLocalProxyXrayConfigOptions()
                }
                val routingSnapshot = desktopSettings.toRoutingConfigRecord()
                val trafficConfigContentById = remember(configLibrary) {
                    configLibrary.configs.associate { config -> config.id to config.content }
                }
                // Only whether it builds is read here (the tunnel builds its own at connect). Latency only orders a
                // balancer's members, so it is not a key: a bulk ping published new latencies ~6 times a second and
                // each rebuilt the whole config. It is built off the UI thread (a custom server's JSON can be tens of
                // KB, a profile plans every server), keeping the previous answer until the new one is ready.
                val selectedServerConfig by produceState<Result<*>?>(
                    null,
                    serverLibrary,
                    configLibrary,
                    localProxyOptions,
                    routingSnapshot,
                    trafficConfigContentById,
                    desktopSettings.subscriptionPingUrl,
                ) {
                    val serverLibrarySnapshot = serverLibrary
                    val configLibrarySnapshot = configLibrary
                    val routing = routingSnapshot
                    val options = localProxyOptions
                    val contentById = trafficConfigContentById
                    val pingUrl = desktopSettings.subscriptionPingUrl
                    val latencySnapshot = latencyByServerIdState.value
                    value = withContext(Dispatchers.Default) {
                        buildDesktopSelectedServerConfig(
                            serverLibrary = serverLibrarySnapshot,
                            configLibrary = configLibrarySnapshot,
                            routing = routing,
                            options = options,
                            trafficConfigContentById = contentById,
                            subscriptionPingUrl = pingUrl,
                            latencyByServerId = latencySnapshot,
                        )
                    }
                }
                val activeProfileName = configLibrary.activeProfile?.name
                val exportProxyServerFullJson: suspend (ProxyServerEditResult) -> String = { editResult ->
                    val serverLibrarySnapshot = serverLibrary
                    val settingsSnapshot = desktopSettings
                    val trafficConfigContentSnapshot = trafficConfigContentById
                    val latencySnapshot = latencyByServerIdState.value.toMap()
                    withContext(Dispatchers.IO) {
                        val copyTarget = editResult.toProxyServerCopyTarget(
                            defaultGroupId = DesktopProxyGroupIds.DefaultManualSubscriptionId,
                        )
                        buildDesktopFullJsonExport(
                            serverLibrary = serverLibrarySnapshot.withProxyServerCopyTarget(copyTarget),
                            settings = settingsSnapshot,
                            trafficConfigContentById = trafficConfigContentSnapshot,
                            latencyByServerId = latencySnapshot,
                        ).getOrThrow()
                    }
                }
                val latestDesktopSettings by rememberUpdatedState(desktopSettings)
                val latestServerLibrary by rememberUpdatedState(serverLibrary)
                val latestConfigLibrary by rememberUpdatedState(configLibrary)
                val latestResourceUpdatingTemplate by rememberUpdatedState(resourceUpdatingTemplate)
                val latestResourceUpdatedMessage by rememberUpdatedState(resourceUpdatedMessage)
                val latestResourceCancelledMessage by rememberUpdatedState(resourceCancelledMessage)
                val latestResourceFailureTemplate by rememberUpdatedState(resourceFailureTemplate)
                val desktopSubscriptionRefreshCoordinator = remember(
                    desktopSharedApplication,
                    desktopSubscriptionRefreshOperation,
                    desktopLocalProxyRuntime,
                ) {
                    DesktopSubscriptionRefreshCoordinator(
                        subscriptionRepository = desktopSharedApplication.subscriptions,
                        isNetworkConnected = ::isDesktopNetworkConnected,
                        refresh = { subscription ->
                            subscriptionUi.url = subscription.url
                            subscriptionUi.updateInProgress = true
                            subscriptionUi.refreshingId = subscription.id
                            try {
                                subscriptionUi.message = desktopText(Res.string.desktop_subscription_refreshing)
                                subscriptionUi.update = null
                                val settings = latestDesktopSettings
                                val proxyRunning = tunnel.coreState.isRunning
                                val fetchOptions = withContext(Dispatchers.IO) {
                                    desktopLocalProxyRuntime.subscriptionFetchOptions(
                                        settings = settings,
                                        subscription = subscription,
                                        coreRunning = proxyRunning,
                                    )
                                }
                                val result = desktopSubscriptionRefreshOperation.run(
                                    request = SubscriptionRefreshLoadRequest(
                                        subscription = subscription,
                                        fetchOptions = fetchOptions,
                                    ),
                                )
                                subscriptionUi.message = desktopSubscriptionRefreshResultMessage(result.refresh)
                                if (shouldReconnectAfterSubscriptionRefresh(
                                        coreIsRunning = tunnel.coreState.isRunning,
                                        previousSelectedServerId = result.previousSelectedServerId,
                                        currentSelectedServerId = result.currentSelectedServerId,
                                    )
                                ) {
                                    tunnel.requestReconnect(desktopText(Res.string.desktop_reason_subscription_updated))
                                }
                                result
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Throwable) {
                                subscriptionUi.message = desktopText(Res.string.desktop_subscription_update_failed, error.message.orEmpty())
                                throw error
                            } finally {
                                subscriptionUi.refreshingId = null
                                subscriptionUi.updateInProgress = false
                            }
                        },
                    )
                }
                val desktopSubscriptionAutoUpdater = remember(desktopSubscriptionRefreshCoordinator) {
                    DesktopSubscriptionAutoUpdater(
                        readLatestTargets = {
                            desktopSharedApplication.subscriptions.catalog.value.subscriptions
                                .map(SubscriptionRecord::toRefreshTarget)
                        },
                        isNetworkConnected = ::isDesktopNetworkConnected,
                        updateAutomatically = desktopSubscriptionRefreshCoordinator::refreshScheduled,
                        nowMillis = System::currentTimeMillis,
                    )
                }
                val desktopSubscriptionAutoUpdateWakeups = remember { Channel<Unit>(Channel.CONFLATED) }
                LaunchedEffect(desktopSubscriptionAutoUpdater, routeSubscriptionCatalog) {
                    desktopSubscriptionAutoUpdater.observeTargets(
                        routeSubscriptionCatalog.subscriptions.map(SubscriptionRecord::toRefreshTarget),
                    )
                    desktopSubscriptionAutoUpdateWakeups.trySend(Unit)
                }
                DesktopAutomaticRefresh(
                    updater = desktopSubscriptionAutoUpdater,
                    enabled = startupSettled && !tunnel.closeRequested,
                    failureSource = "Subscriptions",
                    failureMessage = "Automatic subscription update failed",
                    runDue = desktopSubscriptionAutoUpdater::runDue,
                    nextWakeupAtMillis = desktopSubscriptionAutoUpdater::nextCheckAtMillis,
                    wakeups = desktopSubscriptionAutoUpdateWakeups,
                )
                val desktopResourceFileServices = remember(subscriptionScope, desktopProfileResourceFiles) {
                    DesktopResourceFileServices(
                        scope = subscriptionScope,
                        resourceFiles = desktopProfileResourceFiles,
                        readSettings = { latestDesktopSettings },
                        readProfile = { profileId ->
                            latestConfigLibrary.configs.firstOrNull { it.id == profileId }
                                ?.toTrafficConfigState(desktopResourceProfileFallbackUserAgent())
                        },
                        activeProxy = {
                            desktopLocalProxyRuntime.activeOptions(
                                coreRunning = tunnel.coreState.isRunning,
                            )
                        },
                        prepareFeedback = {
                            DesktopResourceFileUpdateFeedback(
                                onProgress = { displayName, progress, _ ->
                                    val progressText = progress?.let { " ($it%)" }.orEmpty()
                                    resourceFileFeedback.value =
                                        "${latestResourceUpdatingTemplate}: $displayName$progressText"
                                },
                                onComplete = {
                                    resourceFileFeedback.value = latestResourceUpdatedMessage
                                },
                                onFailure = { error ->
                                    val failureText = error.message ?: error::class.simpleName.orEmpty()
                                    resourceFileFeedback.value = if (
                                        error is ResourceFileDownloadCancelledException
                                    ) {
                                        latestResourceCancelledMessage
                                    } else {
                                        latestResourceFailureTemplate.replace("{message}", failureText)
                                    }
                                },
                                mapCancellationError = { _ ->
                                    ResourceFileDownloadCancelledException(latestResourceCancelledMessage)
                                },
                            )
                        },
                        pickFile = { chooseDesktopResourceFile() },
                    )
                }
                val resourceAutoUpdater = remember(desktopResourceFileServices) {
                    DesktopResourceAutoUpdater(
                        readLatestTargets = { latestConfigLibrary.toRefreshTargets() },
                        isNetworkConnected = ::isDesktopNetworkConnected,
                        updateAutomatically = desktopResourceFileServices::updateAutomatically,
                        nowMillis = System::currentTimeMillis,
                    )
                }
                val resourceAutoUpdateWakeups = remember { Channel<Unit>(Channel.CONFLATED) }
                val desktopTrafficConfigProfileFetcher = remember(subscriptionFetcher, desktopLocalProxyRuntime) {
                    DesktopTrafficConfigProfileFetcher(
                        fetcher = subscriptionFetcher,
                        readSettings = { latestDesktopSettings },
                        activeProxy = {
                            desktopLocalProxyRuntime.activeOptions(
                                coreRunning = tunnel.coreState.isRunning,
                            )
                        },
                    )
                }
                val desktopTrafficConfigManualProfileFetcher = remember(subscriptionFetcher) {
                    DesktopTrafficConfigProfileFetcher(
                        fetcher = subscriptionFetcher,
                        readSettings = { latestDesktopSettings },
                        activeProxy = { null },
                    )
                }
                val desktopTrafficConfigAutoRefresh = remember(
                    desktopSharedApplication,
                    desktopTrafficConfigProfileFetcher,
                    configProxyGroupReconciler,
                ) {
                    DesktopTrafficConfigAutoRefresh(
                        readLibrary = { latestConfigLibrary },
                        repository = desktopSharedApplication.trafficConfigs,
                        fetch = desktopTrafficConfigProfileFetcher::fetch,
                        reconcile = configProxyGroupReconciler::reconcile,
                        nowMillis = System::currentTimeMillis,
                        resourceUserAgentFallback = desktopResourceProfileFallbackUserAgent(),
                    )
                }
                val desktopTrafficConfigAutoUpdater = remember(desktopTrafficConfigAutoRefresh) {
                    DesktopTrafficConfigAutoUpdater(
                        readLatestTargets = { latestConfigLibrary.toRefreshTargets() },
                        isNetworkConnected = ::isDesktopNetworkConnected,
                        updateAutomatically = desktopTrafficConfigAutoRefresh::run,
                        nowMillis = System::currentTimeMillis,
                    )
                }
                val desktopTrafficConfigAutoUpdateWakeups = remember { Channel<Unit>(Channel.CONFLATED) }

                LaunchedEffect(desktopResourceFileServices) {
                    withContext(Dispatchers.IO) {
                        runCatching { desktopProfileResourceFiles.deleteInterruptedDownloads() }
                            .onSuccess { deleted -> if (deleted > 0) DesktopLogger.info("ResourceFiles", "Deleted $deleted leftover(s) of interrupted downloads") }
                    }
                    val startupLibrary = latestConfigLibrary
                    val activeOrFirst = startupLibrary.configs.firstOrNull { profile ->
                        profile.id == startupLibrary.selectedConfigId
                    } ?: startupLibrary.configs.firstOrNull()
                    val profile = activeOrFirst?.toTrafficConfigState(desktopResourceProfileFallbackUserAgent())
                    try {
                        desktopResourceFileServices.synchronizeBundledFilesAfterPackageUpdate(profile)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        DesktopLogger.warn(
                            "ResourceFiles",
                            "Failed to synchronize bundled resource files at startup",
                            error,
                        )
                    }
                    // Full geo copies of every profile, and folders of profiles that are gone, give their space back.
                    try {
                        desktopResourceFileServices.cleanUpGeoFiles(
                            startupLibrary.configs.map { it.toTrafficConfigState(desktopResourceProfileFallbackUserAgent()) },
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        DesktopLogger.warn("ResourceFiles", "Failed to clean up geo files at startup", error)
                    }
                }

                // Provider geo files the app does not bundle: Connect waits for them, and a newly selected profile
                // gets them right away.
                fun selectedResourceProfile() = latestConfigLibrary.let { library ->
                    library.configs.firstOrNull { it.id == library.selectedConfigId } ?: library.configs.firstOrNull()
                }?.toTrafficConfigState(desktopResourceProfileFallbackUserAgent())
                DisposableEffect(tunnel, desktopResourceFileServices) {
                    tunnel.beforeConnect = { selectedResourceProfile()?.let { desktopResourceFileServices.installGeoFiles(it) } }
                    onDispose { tunnel.beforeConnect = {} }
                }
                val geoDownloads by desktopResourceFileServices.geoInstaller.state.collectAsState()
                val geoInstallScope = rememberCoroutineScope()
                val selectedProfileNow = selectedResourceProfile()
                LaunchedEffect(desktopResourceFileServices, selectedProfileNow?.resourceFileScope(), selectedProfileNow?.rawConfig) {
                    val profile = selectedResourceProfile() ?: return@LaunchedEffect
                    desktopResourceFileServices.installGeoFiles(profile)
                    desktopResourceFileServices.prebuildGeoFiles(profile)
                }

                LaunchedEffect(resourceAutoUpdater, latestConfigLibrary) {
                    val library = latestConfigLibrary
                    val profiles = library.toTrafficConfigStates()
                    resourceAutoUpdater.observeTargets(
                        profiles.map { profile ->
                            profile.toDesktopTrafficConfigRefreshTarget(
                                resourceLastUpdatedAtMillis = desktopProfileResourceFiles.lastGeoFetchAtMillis(profile),
                            )
                        },
                    )
                    val activeOrFirst = profiles.firstOrNull { profile ->
                        profile.id == library.selectedConfigId
                    } ?: profiles.firstOrNull()
                    resourceAutoUpdater.observeActiveProfile(
                        ActiveGeoResourceRefreshTrigger(
                            profileId = activeOrFirst?.id ?: 0,
                            customGeoIpUrl = activeOrFirst?.resourceSettings?.customGeoIpUrl.orEmpty(),
                            customGeoSiteUrl = activeOrFirst?.resourceSettings?.customGeoSiteUrl.orEmpty(),
                        ),
                    )
                    resourceAutoUpdateWakeups.trySend(Unit)
                }

                DesktopAutomaticRefresh(
                    updater = resourceAutoUpdater,
                    enabled = startupSettled && !tunnel.closeRequested,
                    failureSource = "ResourceFiles",
                    failureMessage = "Automatic resource update failed",
                    runDue = resourceAutoUpdater::runDue,
                    nextWakeupAtMillis = resourceAutoUpdater::nextCheckAtMillis,
                    wakeups = resourceAutoUpdateWakeups,
                )

                LaunchedEffect(desktopTrafficConfigAutoUpdater, latestConfigLibrary) {
                    desktopTrafficConfigAutoUpdater.observeTargets(latestConfigLibrary.toRefreshTargets())
                    desktopTrafficConfigAutoUpdateWakeups.trySend(Unit)
                }

                DesktopAutomaticRefresh(
                    updater = desktopTrafficConfigAutoUpdater,
                    enabled = startupSettled && !tunnel.closeRequested,
                    failureSource = "TrafficConfig",
                    failureMessage = "Automatic profile refresh failed",
                    runDue = desktopTrafficConfigAutoUpdater::runDue,
                    nextWakeupAtMillis = desktopTrafficConfigAutoUpdater::nextCheckAtMillis,
                    wakeups = desktopTrafficConfigAutoUpdateWakeups,
                )
                // The rules the running configuration did not apply, kept from a connect until the tunnel is gone.
                var unappliedRoutingRules by remember { mutableStateOf<List<String>>(emptyList()) }
                val desktopTunnelController = remember(coreController, systemProxyManager) {
                    createDesktopTunnelController(
                        coreController = coreController,
                        systemProxyManager = systemProxyManager,
                        localProxyRuntime = desktopLocalProxyRuntime,
                        localProxyReadiness = localProxyReadiness,
                        resourceFiles = desktopProfileResourceFiles,
                        coreLogs = desktopCoreLogs,
                        readSettings = { latestDesktopSettings },
                        readServers = { latestServerLibrary },
                        readConfigs = { latestConfigLibrary },
                        readLatency = { latencyByServerIdState.value },
                        activateNetworkProfile = { current ->
                            val activated = current.withNetworkActivatedProfile(currentDesktopNetwork())
                            val id = activated.selectedConfigId
                            if (activated === current || id == null) {
                                current
                            } else {
                                // Called inside a connect, so no reconnect is requested for this change.
                                runCatching {
                                    desktopSharedApplication.trafficConfigs
                                        .transformLatest { latest -> DesktopConfigLibraries.select(latest, id) }
                                }.onSuccess { saved ->
                                    configLibrary = saved
                                    subscriptionScope.launch {
                                        runCatchingCancellable { configProxyGroupReconciler.reconcile() }.onFailure { error ->
                                            serverLibraryMessage =
                                                desktopText(Res.string.desktop_groups_sync_failed, error.message.orEmpty())
                                        }
                                    }
                                }.onFailure { error ->
                                    DesktopLogger.error("NetworkProfile", "Could not save the network's profile", error)
                                }.getOrDefault(activated)
                            }
                        },
                        tunHost = desktopTunHost,
                        onUnappliedRulesChanged = { rules -> unappliedRoutingRules = rules },
                    ).also(tunnel::attach)
                }
                val selectedTunnelProfileId = configLibrary.selectedConfigId?.toString()
                    ?: serverLibrary.selectedServerId?.toString()
                    ?: "selected-server"

                stopSelectedSubscriptionServer.action = tunnel::stopForActiveServerDeletion

                LaunchedEffect(tunnel, desktopTunnelController) { tunnel.observeCore() }

                LaunchedEffect(tunnel.pendingReconnectReason, tunnel.pendingReconnectRevision, tunnel.closeRequested) {
                    tunnel.runPendingReconnect(
                        selectedProfileId = selectedTunnelProfileId,
                        systemProxyEnabled = { desktopSettings.useSystemProxy },
                    )
                }

                // A measurement started before a tunnel change would report the wrong path.
                LaunchedEffect(tunnel.coreState.isRunning) {
                    desktopDiagnostics.stopAll()
                    connectionLatencyTest.cancel()
                }

                LaunchedEffect(tunnel.closeRequested) {
                    if (tunnel.closeRequested) {
                        tunnel.shutDown {
                            // Should a coroutine of the start still block in I/O, the process ends anyway.
                            startDesktopExitWatchdog()
                            exitApplication()
                        }
                    }
                }

                /** Selects a server and moves a running tunnel to it, from the server list or the site checker. */
                fun selectDesktopServer(serverId: Int) {
                    subscriptionScope.launch {
                        withContext(libraryWrites) {
                            runCatching { proxyServerRepository.selectAndCommit(serverId) }
                        }
                            .onSuccess {
                                serverLibraryMessage = desktopText(Res.string.desktop_server_selected)
                                if (tunnel.coreState.isRunning) {
                                    tunnel.requestReconnect(desktopText(Res.string.desktop_server_changed))
                                }
                            }
                            .onFailure { error ->
                                serverLibraryMessage = desktopText(Res.string.desktop_server_selection_save_failed, error.message.orEmpty())
                            }
                    }
                }

                fun startDesktopHomeLatencyTest(
                    targets: List<Pair<Int, features.proxy.server.model.ProxyServer<*>>>,
                    subscriptionId: Int? = null,
                    onFinished: () -> Unit = {},
                ): Job {
                    // A bulk run measures the selected server too; the connection probe must not overwrite it later.
                    connectionLatencyTest.cancel()
                    if (subscriptionId != null && pingingSubscriptionIds.isNotEmpty()) {
                        return subscriptionScope.launch(start = CoroutineStart.UNDISPATCHED) { }
                    }
                    if (subscriptionId != null) pingingSubscriptionIds = pingingSubscriptionIds + subscriptionId
                    val latencyTimeout = Duration.ofMillis(
                        resolveProxyHomeLatencyTimeoutMillis(
                            desktopSettings.subscriptionPingTimeoutMillis,
                        ).toLong(),
                    )
                    // One run uses the mode and URL captured when it starts.
                    val httpPingMode = desktopSettings.subscriptionPingMode == app.modes.SubscriptionPingModeHttp
                    val httpPingUrl = resolveProxyHomeLatencyUrl(desktopSettings.subscriptionPingUrl)
                    // Decoded once per run, and only when a balancer is pinged: every balancer of the run reads the
                    // same library, and decoding all of it again for each one made a big library slow to ping.
                    val libraryRecords by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
                        serverLibrary.servers.mapNotNull { stored ->
                            stored.decode().getOrNull()?.let { decoded ->
                                ProxyServerRow(
                                    id = stored.id,
                                    groupId = stored.subscriptionId ?: DesktopProxyGroupIds.DefaultManualSubscriptionId,
                                    server = decoded,
                                )
                            }
                        }
                    }
                    val runner = DesktopProxyHomeLatencyRunner(
                        scope = subscriptionScope,
                        subscriptionPingConcurrency = desktopSettings.subscriptionPingConcurrency,
                        // A strategy group is measured through its members, as on Android.
                        tcpTester = DesktopStrategyGroupAwareTester(
                            members = { group ->
                                resolveStrategyGroupMembers(
                                    strategyGroup = group,
                                    servers = libraryRecords,
                                    trafficConfigContentById = trafficConfigContentById,
                                    stripLeadingFlag = { value -> value.stripLeadingCountryFlag() },
                                ).map { record -> record.server }
                            },
                            concurrency = desktopSettings.subscriptionPingConcurrency,
                        ) { server ->
                            val endpoint = server.desktopTcpEndpointOrNull()
                            when {
                                endpoint == null -> DesktopServerLatencyResult.Error("No direct server endpoint")
                                httpPingMode -> httpLatencyTester.test(
                                    server = server,
                                    url = httpPingUrl,
                                    timeoutMillis = latencyTimeout.toMillis().toInt(),
                                )
                                else -> awaitBlockingProbe {
                                    latencyTester.measure(
                                        host = endpoint.host,
                                        port = endpoint.port,
                                        timeout = latencyTimeout,
                                    )
                                }
                            }
                        },
                        jobOwner = desktopHomeLatencyJobOwner,
                        readTestingServerIds = { testingServerIds },
                        publishTestingServerIds = { testingServerIds = it },
                        readLatencyByServerId = { latencyByServerId },
                        publishLatencyByServerId = { latencyByServerId = it },
                        latencyDoneTemplate = latencyDoneTemplate,
                        noTestableServersMessage = noTestableServersMessage,
                        publishMessage = { serverLibraryMessage = it },
                    )
                    return runner.start(targets) {
                        if (subscriptionId != null) {
                            pingingSubscriptionIds = pingingSubscriptionIds - subscriptionId
                        }
                        onFinished()
                    }
                }

                suspend fun withHomeDeleteRuntime(
                    operation: suspend (
                        stopService: suspend () -> ProxyServerStopOutcome,
                        applyStoppedState: () -> Unit,
                        onStopFailed: suspend (Throwable) -> Unit,
                    ) -> Unit,
                ) = tunnel.withServerDeletionRuntime(
                    onStopFailed = { error ->
                        serverLibraryMessage = desktopText(Res.string.desktop_servers_delete_failed, error.message.orEmpty())
                    },
                    operation = operation,
                )

                suspend fun runHomeBulkDelete(
                    serverIds: Set<Int>,
                    selectedServerId: Int?,
                    tunnelRunning: Boolean,
                    serviceOperationInProgress: Boolean,
                    deletedTemplate: String,
                    emptyMessage: String,
                ) {
                    if (serverIds.isEmpty()) {
                        serverLibraryMessage = emptyMessage
                        return
                    }
                    withHomeDeleteRuntime { stopService, applyStoppedState, onStopFailed ->
                        runDesktopProxyHomeBulkDelete(
                            serverIds = serverIds,
                            selectedServerId = selectedServerId,
                            tunnelRunning = tunnelRunning,
                            serviceOperationInProgress = serviceOperationInProgress,
                            stopService = stopService,
                            applyStoppedState = applyStoppedState,
                            dispatchDelete = {
                                desktopSharedApplication.store.dispatchAndAwait(
                                    SharedApplicationAction.RemoveProxyServers(serverIds),
                                ).outcome
                            },
                            onDeleted = {
                                serverLibraryMessage = deletedTemplate.formatTemplate("count" to serverIds.size)
                            },
                            onDeleteError = { error ->
                                serverLibraryMessage = desktopText(Res.string.desktop_servers_delete_failed, error.message.orEmpty())
                            },
                            onStopFailed = onStopFailed,
                        )
                    }
                }

                val desktopPrepareSubscription: suspend (DesktopSubscriptionInstallUri) -> Result<String> = { install ->
                                try {
                                    val installed = desktopSubscriptionRefreshCoordinator.install(install)
                                    val refreshMessage = installed.refreshResult.fold(
                                        onSuccess = { result -> desktopSubscriptionRefreshResultMessage(result.refresh) },
                                        onFailure = { error ->
                                            desktopText(Res.string.desktop_subscription_update_failed, error.message.orEmpty())
                                        },
                                    )
                                    val message = formatSubscriptionInstallMessage(
                                        existingTitle = installed.preparation.existingTitle,
                                        refreshMessage = refreshMessage,
                                        existingUrlTemplate = subscriptionInstallExistingUrlTemplate,
                                    )
                                    subscriptionUi.message = message
                                    Result.success(message)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Throwable) {
                                    Result.failure(error)
                                }
                            }
                val desktopProxyImportRunner = remember {
                    DesktopProxyImportRunner(
                        readSettings = { desktopSettings },
                        readServers = { serverLibrary },
                        readSubscriptions = { subscriptionLibrary },
                        publishSubscriptions = { subscriptionLibrary = it },
                        readConfigs = { configLibrary },
                        publishConfigs = { configLibrary = it },
                        store = desktopSharedApplication.store,
                        fetcher = subscriptionFetcher,
                        isTunnelRunning = { tunnel.coreState.isRunning },
                        requestReconnect = tunnel::requestReconnect,
                    )
                }
                val desktopImportProxies: suspend (DesktopProxyImportInput) -> Result<String> = desktopProxyImportRunner::run
                val desktopTransformConfigs: ((DesktopConfigLibrary) -> DesktopConfigLibrary) -> DesktopConfigLibrary = { transform ->
                    val result = desktopSharedApplication.trafficConfigs.transformLatestWithPrevious(transform)
                    configLibrary = result.updated
                    val proxyGroupInputsChanged =
                        result.previous.configs != result.updated.configs ||
                            result.previous.selectedConfigId != result.updated.selectedConfigId
                    if (proxyGroupInputsChanged) {
                        subscriptionScope.launch {
                            try {
                                configProxyGroupReconciler.reconcile()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Throwable) {
                                serverLibraryMessage =
                                    desktopText(Res.string.desktop_groups_sync_failed, error.message.orEmpty())
                            }
                        }
                    }
                    if (tunnel.coreState.isRunning && result.updated.activeProfileChangedFrom(result.previous)) {
                        tunnel.requestReconnect(desktopText(Res.string.desktop_reason_active_profile_changed))
                    }
                    result.updated
                }
                val desktopLinkImporter = DesktopLinkImporter(
                    installSubscription = desktopPrepareSubscription,
                    servers = proxyServerRepository,
                    fetchConfig = { url ->
                        desktopTrafficConfigManualProfileFetcher.fetch(
                            TrafficConfigState(
                                id = 0,
                                name = "",
                                rawConfig = "",
                                resourceSettings = TrafficConfigResourceSettings(userAgent = DefaultSubscriptionUserAgent),
                            ),
                            url,
                        )
                    },
                    transformConfigs = { transform -> desktopTransformConfigs(transform) },
                )
                val currentLinkImporter by rememberUpdatedState(desktopLinkImporter)
                LaunchedEffect(approvedImportLinks) {
                    for (link in approvedImportLinks) {
                        val selectedBefore = serverLibrary.selectedServerId
                        val result = currentLinkImporter.import(link)
                        val message = result.getOrElse { error ->
                            listOf(getString(Res.string.skipi_import_failed), error.message.orEmpty())
                                .filter(String::isNotBlank).joinToString(": ")
                        }
                        currentSection = if (link is SkipiDeepLink.TrafficConfig) {
                            SkipiMainDestination.Configs
                        } else {
                            SkipiMainDestination.Proxy
                        }
                        serverLibraryMessage = message
                        if (link is SkipiDeepLink.ManualServer && tunnel.coreState.isRunning &&
                            serverLibrary.selectedServerId != selectedBefore
                        ) {
                            tunnel.requestReconnect(desktopText(Res.string.desktop_import_changed_server))
                        }
                        withContext(Dispatchers.IO) {
                            coreController.nativeForTun().mapCatching { native -> native.notify("SKIPI", message) }
                                .onFailure { error -> DesktopLogger.info("Links", "No notification shown: ${error.message}") }
                        }
                    }
                }
                val pasteIntoWindow: () -> Unit = {
                    subscriptionScope.launch {
                        val text = readDesktopClipboardText().getOrElse { error ->
                            notices.show(error.message ?: desktopText(Res.string.desktop_home_clipboard_read_failed))
                            return@launch
                        }
                        val result = when (val paste = desktopPasteOf(text)) {
                            null -> return@launch
                            is DesktopPaste.ImportLink -> { approvedImportLinks.trySend(paste.link); return@launch }
                            is DesktopPaste.OtherLink -> { incomingLinks.trySend(paste.raw); return@launch }
                            is DesktopPaste.Subscription -> desktopPrepareSubscription(paste.install)
                            is DesktopPaste.Text -> desktopImportProxies(DesktopProxyImportInput.Clipboard(paste.text))
                        }
                        if (result.isSuccess) currentSection = SkipiMainDestination.Proxy
                        notices.show(result.getOrElse { it.message ?: desktopText(Res.string.desktop_home_import_failed) })
                    }
                }
                val desktopToggleTunnel: () -> Unit = {
                    tunnel.toggle(
                        scope = subscriptionScope,
                        profileId = selectedTunnelProfileId,
                        systemProxyEnabled = { desktopSettings.useSystemProxy },
                    )
                }
                var restarting by remember { mutableStateOf(false) }
                fun restartApplication(onFailure: (String) -> Unit) {
                    if (restarting || tunnel.closeRequested) return
                    restarting = true
                    subscriptionScope.launch {
                        restartDesktopApplication(
                            launcher = resolveAutostartLauncher(ProcessHandle.current().info().command().orElse(null)),
                            processId = ProcessHandle.current().pid(),
                            connected = tunnel.desiredRunning,
                            stopTunnel = { tunnel.stopForBackup() },
                            start = { command -> withContext(Dispatchers.IO) { startDetachedProcess(command) } },
                            exit = { tunnel.closeRequested = true },
                            reconnect = desktopToggleTunnel,
                        ).onFailure { error -> onFailure(desktopText(Res.string.desktop_restart_failed, error.message.orEmpty())) }
                        restarting = false
                    }
                }
                // One switch for the tray, the sidebar and the Home menu. A running tunnel reconnects in the new mode.
                val desktopToggleTunMode: () -> Unit = {
                    subscriptionScope.launch {
                        val enable = !desktopSettings.enableTunMode
                        val updated = desktopSettings.copy(enableTunMode = enable)
                        if (enable && desktopTunHost.needsElevation()) {
                            // Windows creates the adapter only for an administrator: the elevated copy starts with TUN on,
                            // and a declined prompt puts the setting back. This instance keeps running its own mode.
                            settingsStore.update { updated }
                            withContext(Dispatchers.IO) { relaunchCurrentProcessElevated() }
                                .onSuccess { tunnel.closeRequested = true }
                                .onFailure { error ->
                                    settingsStore.update { desktopSettings }
                                    tunnel.coreMessage = desktopText(Res.string.desktop_settings_admin_rights_failed, error.message.orEmpty())
                                }
                            return@launch
                        }
                        if (enable) {
                            val reason = withContext(Dispatchers.IO) { desktopTunHost.unavailableReason() }
                            if (reason != null) {
                                tunnel.coreMessage = desktopText(Res.string.settings_tun_mode_unavailable, reason)
                                return@launch
                            }
                        }
                        val reconnect = desktopSettingsNeedReconnect(desktopSettings, updated)
                        desktopSettings = updated
                        if (reconnect && tunnel.coreState.isRunning) {
                            tunnel.requestReconnect(desktopText(Res.string.desktop_reason_connection_settings_changed))
                        }
                        saveSettings()
                    }
                }
                val tunToggleLabel = if (desktopTunHost.hostSupported) {
                    stringResource(if (desktopSettings.enableTunMode) Res.string.tray_tun_disable else Res.string.tray_tun_enable)
                } else {
                    null
                }
                val tunToggleAction = tunToggleLabel?.let { label ->
                    SkipiNavigationAction(label = label, icon = Icons.Rounded.SettingsEthernet, onClick = desktopToggleTunMode)
                }
                LaunchedEffect(tunnel.coreState.isRunning) { connectionClock.update(tunnel.coreState.isRunning) }
                // Link merging from the tray: the switch, and while it runs one entry per link. Core follows the saved setting.
                val updateMultilink: ((MultilinkSettings) -> MultilinkSettings) -> Unit = { change ->
                    subscriptionScope.launch {
                        desktopSettings = desktopSettings.copy(multilink = change(desktopSettings.multilink))
                        saveSettings()
                    }
                }
                val multilinkToggleText = stringResource(
                    if (desktopSettings.multilink.enabled) Res.string.tray_multilink_disable else Res.string.tray_multilink_enable,
                )
                val trayMultilink = DesktopTrayMultilink(
                    toggleLabel = multilinkToggleText,
                    onToggle = { updateMultilink { it.copy(enabled = !it.enabled) } },
                    links = desktopSettings.multilink.trayEntries(multilinkStatus).map { entry ->
                        DesktopTrayLink(
                            label = entry.label,
                            used = entry.used,
                            onToggle = { updateMultilink { it.withLinkUsed(entry.id, !entry.used) } },
                            icon = entry.kind.trayIcon(),
                        )
                    },
                ).takeUnless { desktopMultilink.unsupported }
                val trayConnectText = stringResource(Res.string.tray_connect)
                val trayDisconnectText = stringResource(Res.string.tray_disconnect)
                val trayExitText = stringResource(Res.string.tray_exit)
                val trayStatusText = stringResource(
                    if (tunnel.coreState.isRunning) Res.string.connection_status_connected else Res.string.connection_status_disconnected,
                )
                val trayServerName = remember(serverLibrary.selectedServerId, serverLibrary.servers) {
                    serverLibrary.servers.firstOrNull { it.id == serverLibrary.selectedServerId }
                        ?.decode()?.getOrNull()?.getInfo()?.remarks?.takeIf(String::isNotBlank)
                }
                DesktopTrayIcon(
                    connected = tunnel.coreState.isRunning,
                    multilink = trayMultilink,
                    tooltip = desktopTrayTooltip(trayStatusText, trayServerName),
                    serverName = trayServerName,
                    toggleLabel = when (desktopTrayToggle(tunnel.coreState.isRunning)) {
                        DesktopTrayToggle.Connect -> trayConnectText
                        DesktopTrayToggle.Disconnect -> trayDisconnectText
                    },
                    exitLabel = trayExitText,
                    tunLabel = tunToggleLabel,
                    onToggleTunMode = desktopToggleTunMode,
                    onMenuOpened = { trayMenuOpens++ },
                    statusNotifier = statusNotifier,
                    statusNotifierShown = statusNotifierShown || statusNotifierStarting,
                    actions = trayActions,
                    onToggleWindow = {
                        when (desktopTrayWindowStep(windowShown, windowState.isMinimized, desktopSettings)) {
                            DesktopTrayWindowStep.Show -> {
                                windowShown = true
                                windowState.isMinimized = false
                                shownWindow?.toFront()
                            }
                            DesktopTrayWindowStep.HideToBackground -> windowShown = false
                            DesktopTrayWindowStep.Minimize -> windowState.isMinimized = true
                        }
                    },
                    onToggleTunnel = desktopToggleTunnel,
                    onExit = { tunnel.closeRequested = true },
                    theme = { content ->
                        CompositionLocalProvider(
                            LocalDesktopThemeMode provides desktopSettings.themeMode,
                            LocalDesktopAppearanceSettings provides desktopSettings.toSharedAppearanceSettings(),
                        ) { DesktopAppTheme(content) }
                    },
                )
                // skipi:// links from the command line and from later starts (see main).
                LaunchedEffect(desktopTunnelController) {
                    for (raw in incomingLinks) {
                        val parsed = parseSkipiDeepLinkOrNull(raw)
                        if (parsed != null && !desktopLinkAllowed(parsed, desktopSettings.allowExternalControl)) {
                            DesktopLogger.info("Links", "Ignored ${redactSkipiLinkForLog(raw)}: external control is off")
                            val blocked = getString(Res.string.desktop_external_control_blocked)
                            withContext(Dispatchers.IO) {
                                coreController.nativeForTun().mapCatching { native -> native.notify("SKIPI", blocked) }
                            }
                            continue
                        }
                        when (val link = parsed) {
                            null -> DesktopLogger.info("Links", "Ignored unknown link ${redactSkipiLinkForLog(raw)}")
                            SkipiDeepLink.Open -> {
                                windowShown = true
                                windowState.isMinimized = false
                                shownWindow?.toFront()
                            }
                            SkipiDeepLink.Close -> tunnel.closeRequested = true
                            is SkipiDeepLink.Theme -> {
                                // Any web page can send this link: the colours are shown and nothing is saved until approved.
                                pendingThemeLink = link.theme
                                windowShown = true
                                windowState.isMinimized = false
                                shownWindow?.toFront()
                            }
                            SkipiDeepLink.Connect, SkipiDeepLink.Disconnect, SkipiDeepLink.Toggle -> {
                                val command = desktopTunnelCommandFor(link, running = tunnel.desiredRunning)
                                DesktopLogger.info("Links", "${redactSkipiLinkForLog(raw)} -> $command")
                                if (command != DesktopTunnelCommand.None) {
                                    desktopToggleTunnel()
                                    delay(100)
                                    while (tunnel.operationInProgress) delay(100)
                                }
                                // The window is usually hidden when a shortcut sends a link, so say what happened.
                                val outcome = desktopLinkOutcome(command, runningAfter = tunnel.coreState.isRunning)
                                val status = getString(
                                    when (outcome) {
                                        DesktopLinkOutcome.Connected -> Res.string.notification_vpn_connected
                                        DesktopLinkOutcome.Disconnected -> Res.string.notification_vpn_disconnected
                                        DesktopLinkOutcome.ConnectFailed -> Res.string.notification_vpn_connect_failed
                                        DesktopLinkOutcome.DisconnectFailed -> Res.string.notification_vpn_disconnect_failed
                                    },
                                )
                                val failed = outcome == DesktopLinkOutcome.ConnectFailed || outcome == DesktopLinkOutcome.DisconnectFailed
                                val text = desktopLinkNotificationText(status, if (failed) tunnel.coreMessage else "")
                                withContext(Dispatchers.IO) {
                                    coreController.nativeForTun()
                                        .mapCatching { native -> native.notify(text.title, text.body) }
                                        .onFailure { error -> DesktopLogger.info("Links", "No notification shown: ${error.message}") }
                                }
                            }
                            is SkipiDeepLink.Subscription,
                            is SkipiDeepLink.ManualServer,
                            is SkipiDeepLink.TrafficConfig,
                            -> {
                                // Any web page can send this link: nothing is added until approved.
                                if (pendingImportLinks.size < MaxPendingImportLinks) pendingImportLinks.add(link)
                                windowShown = true
                                windowState.isMinimized = false
                                shownWindow?.toFront()
                            }
                        }
                    }
                }
                var autoConnectHandled by remember { mutableStateOf(false) }
                LaunchedEffect(desktopTunnelController) {
                    if (autoConnectHandled) return@LaunchedEffect
                    autoConnectHandled = true
                    val hasSelection = configLibrary.selectedConfigId != null || serverLibrary.selectedServerId != null
                    if (shouldAutoConnectOnOpen(desktopSettings, hasSelection, tunnel.coreState.isRunning, connectRequested)) {
                        autoConnectWithRetry(
                            connect = {
                                // A manual connect in progress is the user's; do not flip it back.
                                if (!tunnel.desiredRunning && !tunnel.coreState.isRunning) {
                                    desktopToggleTunnel()
                                    delay(100)
                                    while (tunnel.operationInProgress) delay(100)
                                }
                            },
                            isRunning = { tunnel.coreState.isRunning },
                            intentVersion = { tunnel.intentVersion },
                            shouldStop = { tunnel.closeRequested || tunnel.desiredRunning },
                            onAttemptFailed = { attempt, waitMillis ->
                                DesktopLogger.info(
                                    "AutoConnect",
                                    if (waitMillis > 0) {
                                        "Attempt $attempt failed (${tunnel.coreMessage}); retrying in ${waitMillis / 1000}s"
                                    } else {
                                        "Attempt $attempt failed (${tunnel.coreMessage}); giving up"
                                    },
                                )
                            },
                        )
                    }
                }
                    val automationPlan = desktopNetworkObservationPlan(desktopSettings)
                    LaunchedEffect(
                        automationPlan.shouldListen,
                        desktopSettings.enableNetworkAutomation,
                        desktopSettings.enableOnDemandVpn,
                        desktopSettings.networkAutomationRules,
                    ) {
                        if (!automationPlan.shouldListen) return@LaunchedEffect
                        runDesktopNetworkAutomation(
                            plan = automationPlan,
                            readSettings = { desktopSettings },
                            readServers = { serverLibrary },
                            readConfigs = { configLibrary },
                            tunnel = tunnel,
                            proxyServerRepository = proxyServerRepository,
                            toggleTunnel = desktopToggleTunnel,
                        )
                    }
    if (windowShown) Window(
        state = windowState,
        onKeyEvent = { event ->
            if (currentSection == SkipiMainDestination.Settings && isSettingsSearchShortcut(event.key, event.type, event.isCtrlPressed, event.isMetaPressed)) {
                settingsSearch.requestSearchField()
                true
            } else if (desktopSettings.onboardingCompleted &&
                isPasteShortcut(event.key, event.type, event.isCtrlPressed, event.isMetaPressed, event.isAltPressed, event.isShiftPressed)
            ) {
                pasteIntoWindow()
                true
            } else {
                isEscapeBack(event.key, event.type) && goBack()
            }
        },
        // Closing is handled from the composable below so it can serialize with an
        // in-flight connect/reconnect and keep Core alive if proxy restoration fails.
        onCloseRequest = {
            when (desktopWindowCloseAction(desktopSettings, trayAvailable)) {
                DesktopWindowCloseAction.ExitApplication -> tunnel.closeRequested = true
                DesktopWindowCloseAction.HideToBackground -> windowShown = false
            }
        },
        title = "SKIPI",
        icon = org.jetbrains.compose.resources.painterResource(Res.drawable.ic_skipi_logo),
    ) {
        DisposableEffect(window) {
            shownWindow = window
            windowFocused = window.isFocused
            val focusListener = object : java.awt.event.WindowFocusListener {
                override fun windowGainedFocus(event: java.awt.event.WindowEvent?) { windowFocused = true }
                override fun windowLostFocus(event: java.awt.event.WindowEvent?) { windowFocused = false }
            }
            window.addWindowFocusListener(focusListener)
            onDispose {
                window.removeWindowFocusListener(focusListener)
                windowFocused = false
                shownWindow = null
            }
        }
        CompositionLocalProvider(
            LocalDesktopThemeMode provides desktopSettings.themeMode,
            LocalDesktopAppearanceSettings provides desktopSettings.toSharedAppearanceSettings(),
            LocalNavigationReselectToken provides (reselectTokens[currentSection] ?: 0),
            app.skipi.ui.components.LocalBackActions provides backActions,
            app.skipi.ui.settings.search.LocalSettingsSearchController provides settingsSearch,
            app.skipi.ui.components.LocalConfirmDeletion provides desktopSettings.confirmDeletion,
            app.skipi.ui.feedback.LocalTipNotifier provides notices,
        ) {
            DesktopAppTheme {
                DesktopWindowChrome(
                    background = app.skipi.ui.theme.SkipiTheme.colors.background,
                    isDark = app.skipi.ui.theme.SkipiTheme.colors.isDark,
                )
                pendingThemeLink?.let { incoming ->
                    app.skipi.ui.settings.CustomThemeLinkDialog(
                        theme = incoming,
                        library = desktopSettings.customThemes.toCustomThemes(),
                        onAdd = {
                            val imported = features.config.importCustomTheme(desktopSettings.customThemes, incoming)
                            // Adding a theme switches to it.
                            val next = desktopSettings.copy(customThemes = imported.storage).withCustomTheme(incoming)
                            desktopSettings = next
                            saveSettings()
                            pendingThemeLink = null
                        },
                        onDismiss = { pendingThemeLink = null },
                    )
                }
                pendingImportLinks.firstOrNull()?.let { incoming ->
                    app.skipi.ui.components.WarningConfirmDialog(
                        show = true,
                        title = stringResource(Res.string.external_import_confirm_title),
                        summary = stringResource(
                            Res.string.external_import_confirm_message,
                            incoming.confirmationTarget()
                                .ifBlank { stringResource(Res.string.external_import_inline_content) },
                        ),
                        dismissText = stringResource(Res.string.common_cancel),
                        confirmText = stringResource(Res.string.external_import_confirm_accept),
                        onDismissRequest = { pendingImportLinks.remove(incoming) },
                        onConfirm = {
                            pendingImportLinks.remove(incoming)
                            approvedImportLinks.trySend(incoming)
                        },
                    )
                }
                DesktopAppBackground(
                    settings = desktopSettings,
                    isConnected = backgroundConnected,
                    decorativeMotion = desktopDecorativeMotion(windowShown, windowState.isMinimized, windowFocused, systemAnimations),
                    reduceMotion = !systemAnimations,
                ) {
                Surface(
                    modifier = Modifier.fillMaxSize().onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { event ->
                        // The mouse's back button does what Escape does.
                        if (event.button == PointerButton.Back && goBack()) {
                            event.changes.forEach { change -> change.consume() }
                        }
                    },
                    color = androidx.compose.ui.graphics.Color.Transparent,
                ) {
                val sidebar = desktopSettings.onboardingCompleted && desktopSettings.navigationStyle == 1
                Row(Modifier.fillMaxSize()) {
                if (sidebar) DesktopSidebarNavigation(
                    selected = currentSection,
                    onSelect = selectSection,
                    actions = skipiToolActions(SkipiTool.defaultPinned, openTool) + listOfNotNull(tunToggleAction),
                    expanded = !desktopSettings.sidebarCollapsed,
                    onExpandedChange = { expanded ->
                        desktopSettings = desktopSettings.copy(sidebarCollapsed = !expanded)
                        saveSettings()
                    },
                )
                Box(Modifier.weight(1f).fillMaxHeight()) {
                Scaffold(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    bottomBar = {
                        if (desktopSettings.onboardingCompleted && desktopSettings.navigationStyle != 1) DesktopBottomNavigation(
                            sizeSetting = desktopSettings.bottomBarSize ?: 1,
                            selected = currentSection,
                            onSelect = selectSection,
                        )
                    },
                ) { scaffoldPadding ->
                    // Without the bottom bar nothing lifts the page off the window's lower edge, so the lists ran into it.
                    val contentPadding = if (sidebar) {
                        PaddingValues(
                            start = scaffoldPadding.calculateStartPadding(LayoutDirection.Ltr),
                            top = scaffoldPadding.calculateTopPadding(),
                            end = scaffoldPadding.calculateEndPadding(LayoutDirection.Ltr),
                            bottom = scaffoldPadding.calculateBottomPadding() + 16.dp,
                        )
                    } else {
                        scaffoldPadding
                    }
                    val desktopBackupHost = remember {
                        object : DesktopBackupHost {
                            override fun currentUserData() = DesktopUserData(
                                settings = latestDesktopSettings,
                                servers = latestServerLibrary,
                                subscriptions = subscriptionLibrary,
                                configs = latestConfigLibrary,
                            )

                            override suspend fun stopTunnel(): Result<Unit> = tunnel.stopForBackup()

                            override suspend fun apply(userData: DesktopUserData): Result<Unit> {
                                val saved = withContext(Dispatchers.IO) {
                                    runCatching {
                                        DesktopServerLibraries.saveDefault(userData.servers).getOrThrow()
                                        DesktopSubscriptionLibraries.saveDefault(userData.subscriptions).getOrThrow()
                                        DesktopConfigLibraries.saveDefault(userData.configs).getOrThrow()
                                        settingsStore.write(userData.settings).getOrThrow()
                                    }
                                }
                                saved.onSuccess {
                                    serverLibrary = userData.servers
                                    subscriptionLibrary = userData.subscriptions
                                    configLibrary = userData.configs
                                    desktopSettings = userData.settings
                                    // A write queued before the restore may have run in between.
                                    settingsStore.update { desktopSettings }
                                    withContext(Dispatchers.IO) {
                                        desktopCoreLogs.pruneOlderThanDays(userData.settings.logRetentionDays)
                                    }
                                }
                                return saved
                            }
                        }
                    }
                    if (!desktopSettings.onboardingCompleted) {
                        val onboardingLocale = remember { DesktopApplicationLocale(java.util.Locale.getDefault(), java.util.Locale::setDefault) }
                        DesktopOnboardingScreen(
                            settings = desktopSettings,
                            serverCount = serverLibrary.servers.size,
                            onSettingsChange = { next ->
                                if (next.languageTag != desktopSettings.languageTag) onboardingLocale.apply(next.languageTag)
                                desktopSettings = next
                                saveSettings()
                            },
                            onImportText = { text, explicit ->
                                importOnDesktopOnboarding(
                                    text = text,
                                    explicit = explicit,
                                    install = desktopPrepareSubscription,
                                    importText = { desktopImportProxies(DesktopProxyImportInput.Clipboard(it)) },
                                    readServers = { serverLibrary },
                                    readSubscriptions = { subscriptionLibrary },
                                )
                            },
                            onFinish = {
                                desktopSettings = desktopSettings.withOnboardingCompleted()
                                saveSettings()
                            },
                        )
                        return@Scaffold
                    }
                    when (currentSection) {
                        SkipiMainDestination.Proxy -> DesktopServerListsGate(
                            serversDecoded,
                            DesktopHomeLists(serverLibrary, subscriptionLibrary, desktopSharedApplication.subscriptions.catalog.value, true, lastGroupStore),
                        ) { lists -> DesktopProxyHome(
                            connectionClock = connectionClock,
                            lastGroupStore = lists.lastGroupStore,
                            connectionLog = desktopConnectionLog.takeIf { desktopSettings.showConnectionLog },
                            activeMember = desktopConnectionLog.activeMember.collectAsState().value,
                            updateBanner = desktopTopBanners(
                                update = appUpdateState.bannerModel()?.let { banner ->
                                    {
                                        SkipiAppUpdateBanner(
                                            banner = banner,
                                            onDismiss = appUpdater::dismiss,
                                            onPrimaryAction = ::runAppUpdateAction,
                                            primaryActionLabel = desktopUpdateActionLabel(banner, appUpdater.installedPackage),
                                        )
                                    }
                                },
                                geo = geoDownloads.takeIf { it.isNotEmpty() }?.let { downloads ->
                                    {
                                        GeoInstallBanner(
                                            items = downloads.map { GeoInstallItem(it.url, it.name, it.downloadedBytes, it.totalBytes, it.failure) },
                                            onRetry = { geoInstallScope.launch { desktopResourceFileServices.geoInstaller.retry() } },
                                            onDismiss = desktopResourceFileServices.geoInstaller::dismiss,
                                        )
                                    }
                                },
                            ),
                            serverLibrary = lists.servers,
                            listsLoaded = lists.loaded,
                            subscriptionLibrary = lists.subscriptions,
                            subscriptionCatalog = lists.catalog,
                            subscriptionUpdate = subscriptionUi.update,
                            serverLink = serverLink,
                            subscriptionUrl = subscriptionUi.url,
                            updatingSubscription = subscriptionUi.updateInProgress,
                            refreshingSubscriptionIds = subscriptionUi.refreshingIds,
                            running = tunnel.coreState.isRunning,
                            tunnelIp = tunnelIp,
                            runtimeOutboundMetric = tunnelMemoryText,
                            connecting = tunnel.operationInProgress && tunnel.desiredRunning,
                            // Keep the connected hero actionable while a reconnect is underway:
                            // the handler records a newer user intent before it observes the
                            // operation guard, so a click on Power can still cancel/reverse it.
                            canToggleTunnel = !tunnel.closeRequested && (
                                tunnel.coreState.isRunning || (
                                    !tunnel.operationInProgress &&
                                    selectedServerConfig?.isSuccess == true && !tunnel.systemProxyRecoveryInProgress
                                    )
                                ),
                            tunnelMessage = tunnel.coreMessage,
                            serverMessage = serverLibraryMessage,
                            subscriptionMessage = subscriptionUi.message,
                            confirmDeletion = desktopSettings.confirmDeletion,
                            activeProfileName = activeProfileName,
                            activeTrafficConfigId = configLibrary.selectedConfigId,
                            trafficConfigContentById = trafficConfigContentById,
                            exportFullJson = exportProxyServerFullJson,
                            latencyByServerId = latencyByServerId,
                            testingServerIds = testingServerIds,
                            connectionTestingServerIds = connectionTestingServerIds,
                            pingingSubscriptionIds = pingingSubscriptionIds,
                            onServerLinkChange = { serverLink = it },
                            onSubscriptionUrlChange = { url ->
                                if (subscriptionUi.updateInProgress) {
                                    subscriptionUi.message = desktopText(Res.string.desktop_wait_subscription_update_done)
                                } else {
                                    subscriptionUi.url = url
                                    subscriptionUi.update = null
                                    subscriptionUi.message = ""
                                }
                            },
                            onToggleTunnel = desktopToggleTunnel,
                            onSelectServer = ::selectDesktopServer,
                            onDeleteServer = { serverId ->
                                val selectedServerId = serverLibrary.selectedServerId
                                val tunnelWasRunning = tunnel.coreState.isRunning
                                val serviceOperationIsInProgress = tunnel.closeRequested || tunnel.operationInProgress ||
                                    tunnel.systemProxyRecoveryInProgress
                                subscriptionScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    withHomeDeleteRuntime { stopService, applyStoppedState, onStopFailed ->
                                        runDesktopProxyHomeSingleDelete(
                                            serverId = serverId,
                                            selectedServerId = selectedServerId,
                                            tunnelRunning = tunnelWasRunning,
                                            serviceOperationInProgress = serviceOperationIsInProgress,
                                            stopService = stopService,
                                            dispatchDeleteIfPresent = {
                                                if (proxyServerRepository.servers.value.none { it.id == serverId }) {
                                                    false
                                                } else {
                                                    desktopSharedApplication.store.dispatch(
                                                        SharedApplicationAction.RemoveProxyServer(serverId),
                                                    )
                                                    true
                                                }
                                            },
                                            applyStoppedState = applyStoppedState,
                                            onDeleted = { serverLibraryMessage = desktopText(Res.string.desktop_server_deleted) },
                                            onMissingServer = {
                                                serverLibraryMessage = desktopText(Res.string.desktop_select_working_server_first)
                                            },
                                            onStopFailed = onStopFailed,
                                        )
                                    }
                                }
                            },
                            onSaveServer = { result, onCompleted ->
                                subscriptionScope.launch {
                                    val outcome = applyProxyServerEditResult(
                                        result = result,
                                        store = desktopSharedApplication.store,
                                        defaultGroupId = DesktopProxyGroupIds.DefaultManualSubscriptionId,
                                    )
                                    when (outcome) {
                                        is ProxyServerEditApplyOutcome.Saved -> {
                                            if (result.serverId == null) {
                                                serverLink = ""
                                                val addedMessage = desktopText(Res.string.desktop_server_added_to_list, result.server.getInfo().remarks)
                                                serverLibraryMessage = addedMessage
                                                if (tunnel.coreState.isRunning && serverLibrary.selectedServerId == outcome.serverId) {
                                                    tunnel.requestReconnect(addedMessage)
                                                }
                                            } else {
                                                serverLibraryMessage = desktopText(Res.string.desktop_server_changed)
                                                if (serverLibrary.selectedServerId == result.serverId && tunnel.coreState.isRunning) {
                                                    tunnel.requestReconnect(desktopText(Res.string.desktop_reason_active_server_changed))
                                                }
                                            }
                                        }

                                        ProxyServerEditApplyOutcome.Deleted -> {
                                            serverLibraryMessage = desktopText(Res.string.desktop_server_deleted)
                                        }

                                        is ProxyServerEditApplyOutcome.Failed -> {
                                            serverLibraryMessage = if (result.serverId == null) {
                                                desktopText(Res.string.desktop_server_save_failed, outcome.reason)
                                            } else {
                                                desktopText(Res.string.desktop_server_changes_save_failed, outcome.reason)
                                            }
                                        }
                                    }
                                    onCompleted(outcome)
                                }
                            },
                            onSelectStrategyMember = { serverId, memberId ->
                                val strategy = serverLibrary.servers
                                    .firstOrNull { it.id == serverId }
                                    ?.decode()
                                    ?.getOrNull() as? StrategyGroup
                                if (strategy == null) {
                                    serverLibraryMessage = desktopText(Res.string.desktop_strategy_group_not_found)
                                } else {
                                    subscriptionScope.launch {
                                        // Whether the change itself worked, so that a failure after it was the save.
                                        var changed = false
                                        withContext(libraryWrites) {
                                            runCatching {
                                                proxyServerRepository.updateLibrary { latest ->
                                                    DesktopServerLibraries.update(
                                                        latest,
                                                        serverId,
                                                        strategy.copy(selectedMemberId = memberId),
                                                    ).also { changed = true }
                                                }
                                            }
                                        }.fold(
                                            onSuccess = {
                                                serverLibraryMessage = desktopText(Res.string.desktop_active_group_server_changed)
                                                if (tunnel.coreState.isRunning) {
                                                    tunnel.requestReconnect(desktopText(Res.string.desktop_reason_active_group_member_changed))
                                                }
                                            },
                                            onFailure = { error ->
                                                val message = if (changed) {
                                                    Res.string.desktop_group_member_save_failed
                                                } else {
                                                    Res.string.desktop_group_member_change_failed
                                                }
                                                serverLibraryMessage = desktopText(message, error.message.orEmpty())
                                            },
                                        )
                                    }
                                }
                            },
                            onMeasureServers = { targets -> startDesktopHomeLatencyTest(targets) },
                            onLaunchHomeLatencyTest = { targets, onFinished ->
                                startDesktopHomeLatencyTest(targets, onFinished = onFinished)
                            },
                            onPingSubscriptionServers = { subscriptionId, targets ->
                                startDesktopHomeLatencyTest(targets, subscriptionId)
                            },
                            onCancelLatencyTests = { desktopHomeLatencyJobOwner.cancel() },
                            onTestConnection = { serverId -> connectionLatencyTest.start(serverId) },
                            onRestartService = restartService@{
                                if (tunnel.closeRequested || tunnel.operationInProgress || tunnel.systemProxyRecoveryInProgress) {
                                    return@restartService
                                }
                                if (selectedServerConfig?.isSuccess != true) {
                                    tunnel.coreMessage = desktopText(Res.string.desktop_select_working_server_first)
                                    return@restartService
                                }
                                desktopHomeLatencyJobOwner.cancel()
                                tunnel.desiredRunning = true
                                tunnel.intentVersion += 1
                                tunnel.requestReconnect(desktopText(Res.string.desktop_reason_restart_core))
                            },
                            onResetTunnel = {
                                // The same full stop as Settings > Backup and reset.
                                subscriptionScope.launch {
                                    serverLibraryMessage = tunnel.stopForBackup().fold(
                                        onSuccess = { desktopText(Res.string.settings_reset_tunnel_completed) },
                                        onFailure = { error ->
                                            desktopText(Res.string.settings_reset_tunnel_failed) + ": " + error.message.orEmpty()
                                        },
                                    )
                                }
                            },
                            onPrepareSubscription = desktopPrepareSubscription,
                            onDeleteDuplicateServers = { currentGroupServerIds ->
                                val duplicateIds = captureDesktopDuplicateProxyServerIds(
                                    library = serverLibrary,
                                    currentGroupServerIds = currentGroupServerIds,
                                )
                                subscriptionScope.launch {
                                    val result = desktopSharedApplication.store.dispatchAndAwait(
                                        SharedApplicationAction.UpdateProxyCatalog { catalog ->
                                            deleteProxyServerRecords(catalog, duplicateIds)
                                        },
                                    )
                                    serverLibraryMessage = when (val outcome = result.outcome) {
                                        SharedApplicationActionOutcome.Completed -> if (duplicateIds.isNotEmpty()) {
                                            duplicatesDeletedTemplate.formatTemplate("count" to duplicateIds.size)
                                        } else noDuplicatesMessage
                                        is SharedApplicationActionOutcome.Rejected -> outcome.reason
                                        is SharedApplicationActionOutcome.Failed -> outcome.reason
                                    }
                                }
                            },
                            onDeleteInvalidServers = { currentGroupServerIds ->
                                val capturedServers = proxyServerRepository.servers.value
                                val selectedServerId = serverLibrary.selectedServerId
                                val tunnelRunning = tunnel.coreState.isRunning
                                val serviceOperationInProgress = tunnel.closeRequested || tunnel.operationInProgress ||
                                    tunnel.systemProxyRecoveryInProgress
                                subscriptionScope.launch {
                                    withHomeDeleteRuntime { stopService, applyStoppedState, onStopFailed ->
                                        runDesktopProxyHomeDeleteInvalidServers(
                                            currentGroupServerIds = currentGroupServerIds,
                                            servers = capturedServers,
                                            selectedServerId = selectedServerId,
                                            tunnelRunning = tunnelRunning,
                                            serviceOperationInProgress = serviceOperationInProgress,
                                            stopService = stopService,
                                            applyStoppedState = applyStoppedState,
                                            dispatchDelete = { capturedIds ->
                                                desktopSharedApplication.store.dispatchAndAwait(
                                                    SharedApplicationAction.RemoveProxyServers(capturedIds),
                                                ).outcome
                                            },
                                            onDeleted = { count ->
                                                serverLibraryMessage = invalidDeletedTemplate.formatTemplate("count" to count)
                                            },
                                            onNoInvalidServers = { serverLibraryMessage = noInvalidMessage },
                                            onDeleteError = { error ->
                                                serverLibraryMessage = desktopText(Res.string.desktop_servers_delete_failed, error.message.orEmpty())
                                            },
                                            onStopFailed = onStopFailed,
                                        )
                                    }
                                }
                            },
                            onDeleteAllServers = { currentGroupServerIds ->
                                val selectedServerId = serverLibrary.selectedServerId
                                val tunnelRunning = tunnel.coreState.isRunning
                                val serviceOperationInProgress = tunnel.closeRequested || tunnel.operationInProgress ||
                                    tunnel.systemProxyRecoveryInProgress
                                subscriptionScope.launch {
                                    runHomeBulkDelete(
                                        serverIds = currentGroupServerIds,
                                        selectedServerId = selectedServerId,
                                        tunnelRunning = tunnelRunning,
                                        serviceOperationInProgress = serviceOperationInProgress,
                                        deletedTemplate = allDeletedTemplate,
                                        emptyMessage = noServersToDeleteMessage,
                                    )
                                }
                            },
                            onSetServersPinned = { serverIds, pinned ->
                                proxyServerRepository.updateLibrary { latest ->
                                    latest.copy(
                                        pinnedServerIds = if (pinned) latest.pinnedServerIds + serverIds
                                        else latest.pinnedServerIds - serverIds,
                                    )
                                }
                            },
                            onSetSectionEdits = { subscriptionId, edits ->
                                subscriptionScope.launch {
                                    desktopSharedApplication.subscriptions.updateCatalog { catalog ->
                                        catalog.withSectionEdits(subscriptionId, edits)
                                    }
                                }
                            },
                            onDeleteServers = { serverIds ->
                                val selectedServerId = serverLibrary.selectedServerId
                                val tunnelRunning = tunnel.coreState.isRunning
                                val serviceOperationInProgress = tunnel.closeRequested || tunnel.operationInProgress ||
                                    tunnel.systemProxyRecoveryInProgress
                                subscriptionScope.launch {
                                    runHomeBulkDelete(
                                        serverIds = serverIds,
                                        selectedServerId = selectedServerId,
                                        tunnelRunning = tunnelRunning,
                                        serviceOperationInProgress = serviceOperationInProgress,
                                        deletedTemplate = allDeletedTemplate,
                                        emptyMessage = noServersToDeleteMessage,
                                    )
                                }
                            },
                            onImport = desktopImportProxies,
                            onSaveSubscriptionGroup = { group, isNew, refreshWhenPreviouslyManual ->
                                val existing = desktopSharedApplication.subscriptions.catalog.value.subscriptions
                                    .firstOrNull { subscription -> subscription.id == group.id }
                                val draft = group.toSubscriptionRecord(existing = existing)
                                runInSubscriptionScope {
                                    desktopSharedApplication.store.subscriptionEditorController.save(
                                        draft = draft,
                                        isNew = isNew,
                                        refreshWhenPreviouslyManual = refreshWhenPreviouslyManual,
                                    )
                                }
                            },
                            onSetSubscriptionEnabled = { subscriptionId, enabled ->
                                runInSubscriptionScope {
                                    desktopSharedApplication.store.subscriptionEditorController.setEnabled(
                                        subscriptionId = subscriptionId,
                                        enabled = enabled,
                                    )
                                }
                            },
                            onMoveGroup = { subscriptionId, offset ->
                                runInSubscriptionScope {
                                    desktopSharedApplication.store.subscriptionEditorController.move(
                                        groupId = subscriptionId,
                                        offset = offset,
                                        fixedGroupId = null,
                                    )
                                }
                            },
                            onDeleteSubscription = { subscriptionId ->
                                val removedSubscription = desktopSharedApplication.subscriptions.catalog.value.subscriptions
                                    .firstOrNull { subscription -> subscription.id == subscriptionId }
                                val selectedServerId = serverLibrary.selectedServerId
                                val groupServerIds = proxyServerRepository.servers.value
                                    .asSequence()
                                    .filter { server -> server.sourceSubscriptionId == subscriptionId }
                                    .mapTo(linkedSetOf()) { server -> server.id }
                                val tunnelWasRunning = tunnel.coreState.isRunning
                                val serviceOperationIsInProgress = tunnel.closeRequested || tunnel.operationInProgress ||
                                    tunnel.systemProxyRecoveryInProgress
                                subscriptionScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    withHomeDeleteRuntime { stopService, applyStoppedState, onStopFailed ->
                                        runDesktopProxyHomeSubscriptionGroupDelete(
                                            groupServerIds = groupServerIds,
                                            selectedServerId = selectedServerId,
                                            tunnelRunning = tunnelWasRunning,
                                            serviceOperationInProgress = serviceOperationIsInProgress,
                                            groupIsBuiltIn = removedSubscription?.builtIn == true,
                                            stopService = stopService,
                                            deleteGroupIfPresent = {
                                                if (desktopSharedApplication.subscriptions.catalog.value.subscriptions.none { it.id == subscriptionId }) {
                                                    false
                                                } else {
                                                    desktopSharedApplication.store.subscriptionEditorController.remove(subscriptionId)
                                                    true
                                                }
                                            },
                                            applyStoppedState = applyStoppedState,
                                            onDeleted = {
                                                if (removedSubscription?.url == subscriptionUi.url) subscriptionUi.url = ""
                                                subscriptionUi.message = desktopText(Res.string.desktop_subscription_deleted)
                                            },
                                            onMissingServer = {
                                                serverLibraryMessage = desktopText(Res.string.desktop_select_working_server_first)
                                            },
                                            onStopFailed = onStopFailed,
                                            onDeleteError = { error ->
                                                subscriptionUi.message = desktopText(Res.string.desktop_subscription_delete_failed, error.message.orEmpty())
                                            },
                                        )
                                    }
                                }
                            },
                            onUpdateSubscriptionById = { subscriptionId ->
                                subscriptionScope.launch {
                                    val result = desktopSubscriptionRefreshCoordinator.refresh(subscriptionId)
                                    val precondition = result.exceptionOrNull()
                                        as? DesktopSubscriptionRefreshPreconditionException
                                    if (precondition != null) {
                                        subscriptionUi.message = precondition.message.orEmpty()
                                    }
                                }
                            },
                            onRefreshAllSubscriptions = {
                                subscriptionScope.launch {
                                    desktopSubscriptionRefreshCoordinator.runBatch {
                                        subscriptionUi.updateInProgress = true
                                        subscriptionUi.refreshingId = null
                                        subscriptionUi.url = ""
                                        try {
                                            subscriptionUi.message = desktopText(Res.string.subscriptions_refreshing)
                                            subscriptionUi.update = null
                                            val result = desktopSubscriptionRefreshBatchRunner.run()
                                            val loaded = result.refresh.updates
                                            val failures = result.refresh.failures
                                            val commit = result.commitResult
                                            val singleFailure = commit?.singleCommitResult?.failure
                                            subscriptionUi.message = desktopSubscriptionBatchRefreshMessage(
                                                updatedCount = loaded.size,
                                                importedServerCount = loaded.sumOf { update -> update.servers.size },
                                                failedCount = failures.size,
                                                firstFailure = failures.firstOrNull()?.error,
                                                singleFailure = singleFailure,
                                                noUpdatesMessage = noSubscriptionUpdatesMessage,
                                                successTemplate = subscriptionRefreshSuccessTemplate,
                                                failedTemplate = subscriptionRefreshFailedTemplate,
                                            )
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Throwable) {
                                            subscriptionUi.message = desktopText(Res.string.desktop_subscriptions_update_failed, error.message.orEmpty())
                                        } finally {
                                            subscriptionUi.updateInProgress = false
                                        }
                                    }
                                }
                            },
                            contentPadding = contentPadding,
                            desktopSettings = desktopSettings,
                            onMoveServer = { fromServerId, toServerId ->
                                runCatching {
                                    proxyServerRepository.updateLibrary { latest ->
                                        latest.copy(
                                            servers = reorderServerInLibrary(
                                                latest.servers,
                                                fromServerId = fromServerId,
                                                toServerId = toServerId,
                                            ),
                                        )
                                    }
                                    Unit
                                }
                            },
                            pinnedTools = if (desktopSettings.navigationStyle == 1) emptyList() else SkipiTool.defaultPinned,
                            onOpenPinnedTool = openTool,
                            extraPinnedActions = if (desktopSettings.navigationStyle == 1) emptyList() else listOfNotNull(tunToggleAction),
                            onCatalog = { catalog -> checkerCatalog = catalog },
                            onHomeLeftColumnExtraChange = { extraDp ->
                                desktopSettings = desktopSettings.copy(homeLeftColumnExtraDp = extraDp)
                                saveSettings()
                            },
                            onHomeFloatingButtonMoved = { position ->
                                desktopSettings = desktopSettings.copy(floatingButtonX = position.x, floatingButtonY = position.y)
                                saveSettings()
                            },
                            onHomeSortModeChange = { mode ->
                                desktopSettings = desktopSettings.copy(proxyServerListSort = mode.toAndroidValue())
                                saveSettings { error ->
                                    tunnel.coreMessage = desktopText(Res.string.desktop_settings_save_failed, error.message.orEmpty())
                                }
                            },
                        ) }

                        SkipiMainDestination.Configs -> key(configsOpenCount) { DesktopConfigsScreen(
                            openRulesOfSelectedProfile = configsStartOnRules,
                            configLibrary = configLibrary,
                            onTransformConfigLibrary = desktopTransformConfigs,
                            fetchUserAgent = DefaultSubscriptionUserAgent,
                            fetchTimeoutSeconds = desktopSettings.subscriptionFetchTimeoutSeconds,
                            fetchProfileDocument = desktopTrafficConfigManualProfileFetcher::fetch,
                            contentPadding = contentPadding,
                            resourceActionScope = subscriptionScope,
                            onResourceFileStatusMessage = { message ->
                                resourceFileFeedback.value = message
                            },
                            desktopSettings = desktopSettings,
                            exportProxyServerFullJson = exportProxyServerFullJson,
                            onApplyGlobalProxyGroupResult = { result, onCompleted ->
                                subscriptionScope.launch {
                                    val outcome = applyProxyServerEditResult(
                                        result = result,
                                        store = desktopSharedApplication.store,
                                        defaultGroupId = DesktopProxyGroupIds.DefaultManualSubscriptionId,
                                    )
                                    onCompleted(outcome)
                                }
                            },
                            proxyServers = routeProxyServers,
                            subscriptionCatalog = routeSubscriptionCatalog,
                            resourceFiles = desktopProfileResourceFiles,
                            latencyByServerId = latencyByServerId,
                            resourceServices = desktopResourceFileServices,
                            resourceFileStatusMessage = resourceFileStatusMessage,
                            unappliedRules = unappliedRoutingRules,
                        ) }

                        SkipiMainDestination.Settings -> key(settingsOpenCount) { DesktopSettingsScreen(
                            settingsStore = settingsStore,
                            latestSettings = { desktopSettings },
                            initialDestination = settingsStart,
                            appUpdateState = appUpdateState,
                            onCheckForAppUpdate = ::checkForAppUpdate,
                            onAppUpdateAction = ::runAppUpdateAction,
                            settings = desktopSettings,
                            diagnostics = desktopDiagnostics,
                            coreLogs = desktopCoreLogs,
                            automationServers = { automationServers.value },
                            backupHost = desktopBackupHost,
                            checker = desktopChecker.host(
                                catalog = { checkerCatalog },
                                tunnelRunning = { tunnel.coreState.isRunning },
                                onConnect = ::selectDesktopServer,
                            ),
                            onSettingsChange = { updated ->
                                val restartRequired = desktopSettingsNeedReconnect(desktopSettings, updated)
                                desktopSettings = updated
                                if (restartRequired && tunnel.coreState.isRunning) {
                                    tunnel.requestReconnect(desktopText(Res.string.desktop_reason_connection_settings_changed))
                                }
                            },
                            contentPadding = contentPadding,
                            isTunnelRunning = tunnel.coreState.isRunning,
                            tunHost = desktopTunHost,
                            escapeHandler = escapeHandler,
                            multilinkStatus = multilinkStatus,
                            multilinkSupported = !desktopMultilink.unsupported,
                            onExitApplication = { tunnel.closeRequested = true },
                            onRestartApplication = ::restartApplication,
                            onClearSystemProxy = {
                                subscriptionScope.launch {
                                    withContext(Dispatchers.IO) { systemProxyManager.forceClear() }
                                        .onSuccess {
                                            tunnel.coreMessage = desktopText(Res.string.desktop_system_proxy_reset)
                                        }
                                        .onFailure { error ->
                                            tunnel.coreMessage = desktopText(Res.string.desktop_system_proxy_reset_failed, error.message.orEmpty())
                                        }
                                }
                            },
                        ) }
                    }
                }
                    // Rounded corners where the content meets the sidebar, in the sidebar's own color.
                    if (sidebar) {
                        val sidebarColors = SkipiTheme.colors
                        SkipiSidebarInnerCorners(
                            colors = SkipiExpressiveNavigationColors(
                                surface = sidebarColors.surface,
                                accent = sidebarColors.accent,
                                onAccent = sidebarColors.onAccent,
                                onSurfaceVariant = sidebarColors.onSurfaceVariant,
                                isDark = sidebarColors.isDark,
                            ),
                        )
                    }
                }
                }
                }
            }
                DesktopNoticeHost(notices)
        }
    }
}
    }
}

private class DesktopSubscriptionServerStopAction {
    var action: suspend () -> Unit = {}

    suspend fun run() = action()
}

/** The update notice and the provider geo install banner, stacked, or null when neither shows. */
private fun desktopTopBanners(
    update: (@Composable () -> Unit)?,
    geo: (@Composable () -> Unit)?,
): (@Composable () -> Unit)? {
    if (update == null && geo == null) return null
    return {
        androidx.compose.foundation.layout.Column {
            update?.invoke()
            geo?.invoke()
        }
    }
}

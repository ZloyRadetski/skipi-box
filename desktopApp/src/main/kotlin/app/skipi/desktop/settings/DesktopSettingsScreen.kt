// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.settings.MultilinkSettingsState
import app.skipi.ui.settings.SkipiMultilinkSettingsScreen
import features.multilink.MultilinkStatus
import app.skipi.ui.settings.search.LocalSettingsSearchController
import app.ProjectInfo
import app.skipi.ui.networkautomation.NetworkAutomationServerOption
import app.skipi.ui.networkautomation.SkipiNetworkAutomationScreen
import app.skipi.ui.resources.desktop_settings_admin_rights_failed
import app.skipi.ui.resources.desktop_settings_automation_saved
import app.skipi.ui.resources.desktop_settings_save_failed
import features.networkautomation.policy.NetworkAutomationRules
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_copied
import app.skipi.ui.resources.network_automation_no_wifi_detected
import app.skipi.ui.resources.access_logs_title
import app.skipi.ui.resources.core_logs_title
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.skipi.ui.diagnostics.SkipiDnsLeakTestScreen
import app.skipi.ui.diagnostics.SkipiIpInfoScreen
import app.skipi.ui.diagnostics.SkipiSpeedTestScreen
import app.skipi.ui.navigation.OnNavigationReselect
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import features.updater.AppUpdateState
import app.skipi.ui.settings.SkipiUrlSchemesScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection


/** Desktop host for shared settings pages and operations owned by the desktop platform. */
@Composable
internal fun DesktopSettingsScreen(
    settings: DesktopAppSettings,
    onSettingsChange: (DesktopAppSettings) -> Unit,
    contentPadding: PaddingValues,
    diagnostics: DesktopDiagnostics,
    coreLogs: DesktopCoreLogs,
    automationServers: List<NetworkAutomationServerOption>,
    backupHost: DesktopBackupHost,
    isTunnelRunning: Boolean = false,
    tunHost: DesktopTunHost? = null,
    escapeHandler: DesktopEscapeHandler = DesktopEscapeHandler(),
    appUpdateState: AppUpdateState = AppUpdateState(),
    onCheckForAppUpdate: suspend () -> DesktopAppUpdateCheck = { DesktopAppUpdateCheck.Failed },
    onAppUpdateAction: () -> Unit = {},
    onClearSystemProxy: (() -> Unit)? = null,
    /** Core's live view of the links for the link merging page. */
    multilinkStatus: MultilinkStatus = MultilinkStatus(),
    multilinkSupported: Boolean = true,
    onExitApplication: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** The one writer of the settings file. */
    settingsStore: DesktopSettingsStore,
    /** The application's live settings: what a save writes, so a save never puts an older snapshot back. */
    latestSettings: () -> DesktopAppSettings,
    /** The page the screen opens on; a pinned tool opens Settings straight on its page. */
    initialDestination: DesktopSettingsDestination = DesktopSettingsDestination.Overview,
    /** "Local VPN DNS" of the active profile; null without a profile. */
    profileLocalDns: Boolean? = null,
) {
    var destination by remember { mutableStateOf(initialDestination) }
    var message by remember { mutableStateOf("") }
    val copiedMessage = org.jetbrains.compose.resources.stringResource(app.skipi.ui.resources.Res.string.common_copied)
    val scope = rememberCoroutineScope()
    var currentSettings by remember(settings) { mutableStateOf(settings) }
    LaunchedEffect(settings) { currentSettings = settings }

    // Android applies settings silently: [routineMessage] is not shown, only a failed save is. A page that has
    // something to say passes it to onMessage after this call, and the save does not erase it.
    fun persist(next: DesktopAppSettings, @Suppress("UNUSED_PARAMETER") routineMessage: String) {
        currentSettings = next
        message = ""
        onSettingsChange(next)
        scope.launch {
            settingsStore.update { latestSettings() }
                .onFailure { error -> message = desktopText(Res.string.desktop_settings_save_failed, error.message.orEmpty()) }
        }
    }

    val noWifiMessage = org.jetbrains.compose.resources.stringResource(app.skipi.ui.resources.Res.string.network_automation_no_wifi_detected)
    val automationSavedMessage = stringResource(Res.string.desktop_settings_automation_saved)
    val goBack: () -> Unit = {
        desktopSettingsParent(destination)?.let { parent -> destination = parent }
    }
    OnNavigationReselect {
        if (destination != DesktopSettingsDestination.Overview) {
            diagnostics.speedTest.stop()
            diagnostics.dnsLeak.stop()
            diagnostics.ipInfo.stop()
            destination = DesktopSettingsDestination.Overview
        }
    }
    val search = LocalSettingsSearchController.current
    LaunchedEffect(search.searchFieldRequested) {
        if (search.searchFieldRequested && destination != DesktopSettingsDestination.Overview) {
            diagnostics.speedTest.stop()
            diagnostics.dnsLeak.stop()
            diagnostics.ipInfo.stop()
            destination = DesktopSettingsDestination.Overview
        }
    }
    val searching = search.query.isNotEmpty()
    DisposableEffect(destination, searching, escapeHandler) {
        escapeHandler.register(
            when {
                destination != DesktopSettingsDestination.Overview -> goBack
                searching -> ({ search.query = "" })
                else -> null
            },
        )
        onDispose { escapeHandler.register(null) }
    }
    when (destination) {
        DesktopSettingsDestination.Overview -> DesktopSettingsOverview(
            settings = currentSettings,
            message = message,
            contentPadding = contentPadding,
            modifier = modifier,
            vpnPage = tunHost != null,
            systemProxyReset = onClearSystemProxy != null,
            onNavigate = { destination = it },
        )
        DesktopSettingsDestination.Vpn -> {
            val tunUnavailableReason by produceState<String?>(initialValue = "…", tunHost) {
                value = withContext(Dispatchers.IO) { tunUnavailableReasonFor(tunHost) }
                value?.let { reason -> DesktopLogger.info("TunHost", "TUN mode unavailable: $reason") }
            }
            DesktopVpnSettings(
                settings = currentSettings,
                profileLocalDns = profileLocalDns,
                tunUnavailableReason = tunUnavailableReason,
                tunNeedsElevation = tunHost?.needsElevation() == true,
                onRequestTunElevation = {
                    // The elevated instance starts with TUN on; a declined UAC prompt puts the setting back.
                    // The file is written before the copy is started, and this process does not reconnect in the
                    // meantime (it is about to exit), so the settings change is not published to the application.
                    val before = currentSettings
                    val enabled = before.copy(enableTunMode = true)
                    currentSettings = enabled
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            relaunchElevatedWithSavedSetting(
                                save = { settingsStore.update { enabled }.map { } },
                                relaunch = { relaunchCurrentProcessElevated() },
                                revert = { settingsStore.update { before } },
                            )
                        }
                        result.onSuccess { onExitApplication() }
                            .onFailure { error ->
                                currentSettings = before
                                message = desktopText(Res.string.desktop_settings_admin_rights_failed, error.message.orEmpty())
                            }
                    }
                },
                onBack = goBack,
                onPersist = ::persist,
                onMessage = { message = it },
                onApplyLaunchOnLogin = { enabled ->
                    resolveAutostartLauncher(ProcessHandle.current().info().command().orElse(null))
                        .mapCatching { launcher -> desktopAutostartFor().apply(enabled, launcher).getOrThrow() }
                },
                onOpenNetworkAutomation = { destination = DesktopSettingsDestination.NetworkAutomation },
                contentPadding = contentPadding,
            )
        }
        DesktopSettingsDestination.Appearance -> DesktopAppearanceSettings(
            settings = currentSettings,
            message = message,
            onBack = goBack,
            onPersist = ::persist,
            onMessage = { message = it },
            contentPadding = contentPadding,
        )
        DesktopSettingsDestination.General -> DesktopGeneralSettings(
            settings = currentSettings,
            message = message,
            onBack = goBack,
            onOpenUrlSchemes = { destination = DesktopSettingsDestination.UrlSchemes },
            onOpenBackupReset = { destination = DesktopSettingsDestination.BackupReset },
            onPersist = ::persist,
            onMessage = { message = it },
            contentPadding = contentPadding,
        )
        DesktopSettingsDestination.LocalProxy -> DesktopLocalProxySettings(
            settings = currentSettings,
            message = message,
            onBack = goBack,
            onPersist = ::persist,
            onClearSystemProxy = onClearSystemProxy,
            contentPadding = contentPadding,
        )
        DesktopSettingsDestination.Subscriptions -> DesktopSubscriptionSettings(
            settings = currentSettings,
            message = message,
            onBack = goBack,
            onPersist = ::persist,
            onOpenPingSettings = { destination = DesktopSettingsDestination.SubscriptionPing },
            onOpenUserAgents = { destination = DesktopSettingsDestination.SubscriptionUserAgents },
            contentPadding = contentPadding,
        )
        DesktopSettingsDestination.SubscriptionPing -> DesktopSubscriptionPingSettings(
            settings = currentSettings,
            onBack = goBack,
            onPersist = ::persist,
            contentPadding = contentPadding,
        )
        DesktopSettingsDestination.SubscriptionUserAgents -> DesktopSubscriptionUserAgents(
            settings = currentSettings,
            onBack = goBack,
            onPersist = ::persist,
            contentPadding = contentPadding,
        )
        DesktopSettingsDestination.BackupReset -> DesktopBackupResetSettings(
            host = backupHost,
            appVersionName = ProjectInfo.VERSION_NAME,
            appVersionCode = ProjectInfo.VERSION_CODE,
            padding = contentPadding,
            onBack = goBack,
            onMessage = { message = it },
        )
        DesktopSettingsDestination.NetworkAutomation -> SkipiNetworkAutomationScreen(
            networkAutomationEnabled = currentSettings.enableNetworkAutomation,
            onDemandEnabled = currentSettings.enableOnDemandVpn,
            rules = currentSettings.networkAutomationRules,
            servers = automationServers,
            padding = contentPadding,
            isWideScreen = true,
            onBack = goBack,
            onNetworkAutomationChange = { enabled ->
                persist(currentSettings.copy(enableNetworkAutomation = enabled), automationSavedMessage)
            },
            onOnDemandChange = { enabled ->
                persist(currentSettings.copy(enableOnDemandVpn = enabled), automationSavedMessage)
            },
            onSaveRule = { rule ->
                persist(
                    currentSettings.copy(
                        networkAutomationRules = NetworkAutomationRules.upsert(currentSettings.networkAutomationRules, rule),
                    ),
                    automationSavedMessage,
                )
            },
            onDeleteRule = { id ->
                persist(
                    currentSettings.copy(
                        networkAutomationRules = NetworkAutomationRules.remove(currentSettings.networkAutomationRules, id),
                    ),
                    automationSavedMessage,
                )
            },
            onRuleEnabledChange = { id, enabled ->
                persist(
                    currentSettings.copy(
                        networkAutomationRules = NetworkAutomationRules.setEnabled(
                            currentSettings.networkAutomationRules, id, enabled,
                        ),
                    ),
                    automationSavedMessage,
                )
            },
            onRequestCurrentWifi = { onSsidReceived ->
                scope.launch {
                    val ssid = withContext(Dispatchers.IO) { readDesktopWifiSsid() }
                    if (ssid.isNullOrBlank()) message = noWifiMessage else onSsidReceived(ssid)
                }
            },
        )
        DesktopSettingsDestination.SpeedTest -> {
            val state by diagnostics.speedTest.state.collectAsState()
            SkipiSpeedTestScreen(
                state = state,
                padding = contentPadding,
                isWideScreen = true,
                onBack = { diagnostics.speedTest.stop(); destination = DesktopSettingsDestination.Overview },
                onStart = diagnostics.speedTest::start,
                onStop = diagnostics.speedTest::stop,
            )
        }
        DesktopSettingsDestination.DnsLeakTest -> {
            val state by diagnostics.dnsLeak.state.collectAsState()
            SkipiDnsLeakTestScreen(
                state = state,
                padding = contentPadding,
                isWideScreen = true,
                onBack = { diagnostics.dnsLeak.stop(); destination = DesktopSettingsDestination.Overview },
                onStart = diagnostics.dnsLeak::start,
                onStop = diagnostics.dnsLeak::stop,
            )
        }
        DesktopSettingsDestination.IpInfo -> {
            val state by diagnostics.ipInfo.state.collectAsState()
            SkipiIpInfoScreen(
                state = state,
                padding = contentPadding,
                isWideScreen = true,
                onBack = { diagnostics.ipInfo.stop(); destination = DesktopSettingsDestination.Overview },
                onRefresh = diagnostics.ipInfo::refresh,
                onCopy = { text, confirmation ->
                    runCatching {
                        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
                    }.onSuccess { message = confirmation }
                },
            )
        }
        DesktopSettingsDestination.UrlSchemes -> SkipiUrlSchemesScreen(
            padding = contentPadding,
            isWideScreen = true,
            onBack = goBack,
            onCopyCommand = { command ->
                copyToClipboard(command).onSuccess { message = copiedMessage }
            },
        )
        DesktopSettingsDestination.Diagnostics -> DesktopLogsSettings(
            settings = currentSettings,
            isTunnelRunning = isTunnelRunning,
            message = message,
            onBack = goBack,
            onPersist = ::persist,
            onMessage = { message = it },
            onPruneLogs = { days -> scope.launch(Dispatchers.IO) { coreLogs.pruneOlderThanDays(days) } },
            onOpenCoreLogs = { destination = DesktopSettingsDestination.CoreLogs },
            onOpenAccessLogs = { destination = DesktopSettingsDestination.AccessLogs },
            contentPadding = contentPadding,
        )
        DesktopSettingsDestination.CoreLogs -> DesktopLogViewer(
            title = stringResource(Res.string.core_logs_title),
            repository = coreLogs.core,
            padding = contentPadding,
            onBack = goBack,
            onClear = coreLogs::clearCore,
            onMessage = { message = it },
        )
        DesktopSettingsDestination.AccessLogs -> DesktopLogViewer(
            title = stringResource(Res.string.access_logs_title),
            repository = coreLogs.access,
            padding = contentPadding,
            onBack = goBack,
            onClear = coreLogs::clearAccess,
            onMessage = { message = it },
        )
        DesktopSettingsDestination.Multilink -> SkipiMultilinkSettingsScreen(
            state = MultilinkSettingsState(
                settings = currentSettings.multilink,
                status = multilinkStatus,
                tunnelRunning = isTunnelRunning,
                coreSupported = multilinkSupported,
            ),
            padding = contentPadding,
            isWideScreen = true,
            onBack = goBack,
            onSettingsChange = { multilink -> persist(currentSettings.copy(multilink = multilink), "") },
        )
        DesktopSettingsDestination.About -> DesktopAboutSettings(
            settings = currentSettings,
            appUpdateState = appUpdateState,
            onCheckForAppUpdate = onCheckForAppUpdate,
            onAppUpdateAction = onAppUpdateAction,
            onAutoCheckChange = { enabled -> persist(currentSettings.copy(autoCheckAppUpdates = enabled), "") },
            onUpdateChannelChange = { channel -> persist(currentSettings.copy(appUpdateChannelId = channel.id), "") },
            onReplayOnboarding = { persist(currentSettings.copy(onboardingCompleted = false), "") },
            onBack = goBack,
            onMessage = { message = it },
            message = message,
            contentPadding = contentPadding,
        )
    }
}

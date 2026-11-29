// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.settings.search.SettingsSearchAnchor
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Language
import app.ProjectInfo
import app.skipi.ui.resources.desktop_settings_appearance_saved
import app.skipi.ui.resources.desktop_settings_copy_failed
import app.skipi.ui.resources.desktop_settings_general_saved
import app.skipi.ui.resources.desktop_settings_graphics_saved
import app.skipi.ui.resources.desktop_settings_http_port_conflict
import app.skipi.ui.resources.desktop_settings_local_proxy_saved
import app.skipi.ui.resources.desktop_settings_logs_saved
import app.skipi.ui.resources.desktop_settings_ping_saved
import app.skipi.ui.resources.desktop_settings_reset_system_proxy
import app.skipi.ui.resources.desktop_settings_reset_system_proxy_summary
import app.skipi.ui.resources.desktop_settings_socks_port_conflict
import app.skipi.ui.resources.desktop_settings_subscriptions_saved
import app.skipi.ui.resources.desktop_settings_system_proxy_header
import app.skipi.ui.resources.desktop_settings_use_system_proxy
import app.skipi.ui.resources.desktop_settings_use_system_proxy_summary
import app.skipi.ui.resources.desktop_settings_user_agents_saved
import app.skipi.ui.resources.Res
import app.skipi.ui.settings.AppearanceSettingValues
import app.skipi.ui.resources.settings_local_proxy_port_invalid
import app.skipi.ui.resources.settings_local_proxy_copied_toast
import app.skipi.ui.resources.settings_local_proxy_generated_toast
import app.skipi.ui.resources.about_bug_report
import app.skipi.ui.resources.about_bug_report_summary
import app.skipi.ui.resources.settings_access_logs
import app.skipi.ui.resources.settings_category_logs
import app.skipi.ui.resources.settings_core_logs
import app.skipi.ui.resources.settings_feedback
import app.skipi.ui.resources.settings_log_level
import app.skipi.ui.resources.settings_log_retention
import app.skipi.ui.resources.settings_log_retention_summary
import app.skipi.ui.resources.settings_logcat
import app.skipi.ui.resources.settings_logs
import app.skipi.ui.resources.settings_record_access_log
import app.skipi.ui.resources.settings_log_retention_14_days
import app.skipi.ui.resources.settings_log_retention_1_day
import app.skipi.ui.resources.settings_log_retention_30_days
import app.skipi.ui.resources.settings_log_retention_3_days
import app.skipi.ui.resources.settings_log_retention_7_days
import app.skipi.ui.resources.settings_log_retention_unlimited
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.ui.settings.SkipiSettingsActionRow
import app.skipi.ui.settings.SkipiSettingsGroup
import app.skipi.ui.settings.SkipiSettingsStatusMessage
import app.skipi.ui.settings.SkipiSettingsSwitchRow
import app.skipi.ui.settings.AppearanceSettingsCapabilities
import app.skipi.ui.settings.GeneralSettingsCapabilities
import app.skipi.ui.settings.GeneralSettingsState
import app.skipi.ui.settings.GeneralSettingsValues
import app.skipi.ui.settings.LogsSettingsLabels
import app.skipi.ui.settings.LogsSettingsState
import app.skipi.ui.settings.SkipiBugReportUri
import app.skipi.ui.settings.rememberLocalProxySettingsLabels
import app.skipi.ui.settings.rememberSubscriptionSettingsLabels
import app.skipi.ui.settings.subscriptionPingSettingsSummary
import app.skipi.ui.settings.SkipiAppearanceSettingsScreen
import app.skipi.ui.settings.SkipiGeneralSettingsScreen
import app.skipi.ui.settings.SkipiLocalProxySettingsScreen
import app.skipi.ui.settings.SkipiLogsSettingsScreen
import app.skipi.ui.settings.SkipiSettingsDestination
import app.skipi.ui.settings.SkipiSettingsHomeScreen
import app.skipi.ui.settings.SkipiSettingsHomeState
import app.skipi.ui.settings.SkipiSubscriptionSettingsScreen
import app.skipi.ui.settings.SkipiSubscriptionPingSettingsScreen
import app.skipi.ui.settings.SubscriptionPingPageState
import app.skipi.ui.settings.SubscriptionUserAgentsScreen
import app.skipi.ui.settings.SubscriptionUserAgentsState
import app.skipi.ui.theme.SkipiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.util.Locale
import app.skipi.app.settings.localNetworkIpAddresses
import app.skipi.ui.settings.isValidLocalProxyPort

@Composable
internal fun DesktopSettingsOverview(
    settings: DesktopAppSettings,
    message: String,
    contentPadding: PaddingValues,
    modifier: Modifier,
    vpnPage: Boolean,
    systemProxyReset: Boolean,
    onNavigate: (DesktopSettingsDestination) -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        SkipiSettingsHomeScreen(
        state = SkipiSettingsHomeState(
            versionLabel = "v${ProjectInfo.VERSION_NAME} (${ProjectInfo.VERSION_CODE})",
            tunMtu = settings.tunMtu,
            localProxyPort = settings.localProxyPort.toString(),
            coreLogLevel = settings.coreLogLevel.uppercase(),
            categoryIconGlyphColor = app.skipi.ui.theme.customColorIfEnabled(settings.customCategoryIconGlyphColor, settings.customColorsEnabled)?.let(::Color),
            visibleDestinations = desktopSettingsVisibleDestinations(vpnPage = vpnPage),
            searchHost = desktopSettingsSearchHost(
                vpnPage = vpnPage,
                systemProxy = isDesktopSystemProxySupported() && systemProxyReset,
            ),
        ),
        onOpenSearchResult = { page -> onNavigate(page.desktopDestination()) },
        padding = contentPadding,
        isWideScreen = true,
        onNavigate = { selected ->
            when (selected) {
                SkipiSettingsDestination.Appearance -> onNavigate(DesktopSettingsDestination.Appearance)
                SkipiSettingsDestination.Vpn -> onNavigate(DesktopSettingsDestination.Vpn)
                SkipiSettingsDestination.General -> onNavigate(DesktopSettingsDestination.General)
                SkipiSettingsDestination.LocalProxy -> onNavigate(DesktopSettingsDestination.LocalProxy)
                SkipiSettingsDestination.Multilink -> onNavigate(DesktopSettingsDestination.Multilink)
                SkipiSettingsDestination.Subscriptions -> onNavigate(DesktopSettingsDestination.Subscriptions)
                SkipiSettingsDestination.NetworkAutomation -> onNavigate(DesktopSettingsDestination.NetworkAutomation)
                SkipiSettingsDestination.BackupReset -> onNavigate(DesktopSettingsDestination.BackupReset)
                SkipiSettingsDestination.SpeedTest -> onNavigate(DesktopSettingsDestination.SpeedTest)
                SkipiSettingsDestination.DnsLeakTest -> onNavigate(DesktopSettingsDestination.DnsLeakTest)
                SkipiSettingsDestination.IpInfo -> onNavigate(DesktopSettingsDestination.IpInfo)
                SkipiSettingsDestination.Logs -> onNavigate(DesktopSettingsDestination.Diagnostics)
                SkipiSettingsDestination.About -> onNavigate(DesktopSettingsDestination.About)
                else -> Unit
            }
        },
            modifier = Modifier.fillMaxSize(),
        )
        if (message.isNotBlank()) {
            Text(
                message,
                color = SkipiTheme.colors.onSurface.copy(alpha = 0.6f),
                fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
            )
        }
    }
}

internal fun desktopAppearanceSettingsCapabilities() = AppearanceSettingsCapabilities(
    systemTheme = false,
    appIcon = false,
    wallpaper = true,
    dynamicColors = true,
    customColors = true,
    fonts = true,
    bottomBarSize = true,
    connectionLog = true,
    navigationStyle = true,
    floatingPowerButton = false,
    subscriptionSwipe = false,
)

@Composable
internal fun DesktopGeneralSettings(
    settings: DesktopAppSettings,
    message: String,
    onBack: () -> Unit,
    onOpenUrlSchemes: () -> Unit,
    onOpenBackupReset: () -> Unit,
    onPersist: (DesktopAppSettings, String) -> Unit,
    onMessage: (String) -> Unit,
    contentPadding: PaddingValues,
) {
    val locale = remember { DesktopApplicationLocale(Locale.getDefault(), Locale::setDefault) }
    val languageMode = GeneralSettingsValues.languageModeOfTag(settings.languageTag)
    // The renderer is a choice of this machine, kept in its own file (see DesktopGraphicsAcceleration.kt), not in
    // the settings a backup carries; it takes effect on the next start.
    val graphicsPreference = remember { currentGraphicsPreferenceDirectory() }
    var graphicsAcceleration by remember { mutableStateOf(readGraphicsAcceleration(graphicsPreference.second, graphicsPreference.first)) }
    val state = GeneralSettingsState(
        languageMode = languageMode,
        enableHaptics = settings.hapticsEnabled,
        enableTrafficStatsNotification = false,
        trafficStatsNotificationRefreshIntervalSeconds = GeneralSettingsValues.MinTrafficRefreshSeconds,
        enableResourceFileNotifications = false,
        enableDeletionConfirmation = settings.confirmDeletion,
        enableBroadcastControl = false,
        closeToBackground = settings.closeToBackground,
        graphicsAcceleration = graphicsAcceleration,
        enableExternalControl = settings.allowExternalControl,
    )
    SkipiGeneralSettingsScreen(
        state = state,
        padding = contentPadding,
        isWideScreen = true,
        onSettingsChange = { transform ->
            val updated = transform(state)
            val languageChanged = updated.languageMode != state.languageMode
            val languageTag = if (languageChanged) GeneralSettingsValues.languageTagOfMode(updated.languageMode) else settings.languageTag
            if (languageChanged) locale.apply(languageTag)
            val next = settings.copy(
                languageTag = languageTag,
                hapticsEnabled = updated.enableHaptics,
                confirmDeletion = updated.enableDeletionConfirmation,
                closeToBackground = updated.closeToBackground,
                allowExternalControl = updated.enableExternalControl,
            )
            var restartNotice: String? = null
            if (updated.graphicsAcceleration != graphicsAcceleration) {
                val directory = graphicsPreference.second
                if (directory != null && writeGraphicsAcceleration(directory, updated.graphicsAcceleration).isSuccess) {
                    graphicsAcceleration = updated.graphicsAcceleration
                    restartNotice = desktopText(Res.string.desktop_settings_graphics_saved)
                }
            }
            onPersist(next, desktopText(Res.string.desktop_settings_general_saved))
            restartNotice?.let(onMessage)
            next.toGeneralSettingsState(graphicsAcceleration)
        },
        onBack = onBack,
        onOpenUrlSchemes = onOpenUrlSchemes,
        onOpenBackupReset = onOpenBackupReset,
        capabilities = GeneralSettingsCapabilities.Desktop,
    )
    if (message.isNotBlank()) SkipiSettingsStatusMessage(message)
}

private fun DesktopAppSettings.toGeneralSettingsState(graphicsAcceleration: Boolean) = GeneralSettingsState(
    languageMode = GeneralSettingsValues.languageModeOfTag(languageTag),
    enableHaptics = hapticsEnabled,
    enableTrafficStatsNotification = false,
    trafficStatsNotificationRefreshIntervalSeconds = GeneralSettingsValues.MinTrafficRefreshSeconds,
    enableResourceFileNotifications = false,
    enableDeletionConfirmation = confirmDeletion,
    enableBroadcastControl = false,
    closeToBackground = closeToBackground,
    graphicsAcceleration = graphicsAcceleration,
    enableExternalControl = allowExternalControl,
)

@Composable
internal fun DesktopAppearanceSettings(
    settings: DesktopAppSettings,
    message: String,
    onBack: () -> Unit,
    onPersist: (DesktopAppSettings, String) -> Unit,
    onMessage: (String) -> Unit,
    contentPadding: PaddingValues,
) {
    var draft by remember(settings) { mutableStateOf(settings) }
    LaunchedEffect(settings) { draft = settings }
    val photoScope = rememberCoroutineScope()
    SkipiAppearanceSettingsScreen(
        state = draft.toAppearanceSettingsState(),
        padding = contentPadding,
        isWideScreen = true,
        hasCustomBackgroundPhoto = DesktopBackgroundPhoto.version >= 0L && DesktopBackgroundPhoto.exists(),
        appIconTitle = "",
        onSettingsChange = { transform ->
            val next = draft.withAppearanceState(transform(draft.toAppearanceSettingsState()))
            draft = next
            onPersist(next, desktopText(Res.string.desktop_settings_appearance_saved))
            next.toAppearanceSettingsState()
        },
        onBack = onBack,
        onChooseBackgroundPhoto = {
            photoScope.launch {
                val source = DesktopBackgroundPhoto.choose() ?: return@launch
                // Decoding and re-encoding a photo takes a while: not on the UI thread.
                if (withContext(Dispatchers.IO) { DesktopBackgroundPhoto.save(source) }) {
                    val next = draft.copy(backgroundStyle = AppearanceSettingValues.BackgroundStylePhoto)
                    draft = next
                    onPersist(next, desktopText(Res.string.desktop_settings_appearance_saved))
                }
            }
        },
        onRemoveBackgroundPhoto = { DesktopBackgroundPhoto.clear() },
        onRequestAppIconSelection = {},
        // The reset itself arrived through onSettingsChange and is saved there.
        onColorsReset = onMessage,
        onCopyText = { text, confirmation ->
            runCatching {
                java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text), null)
            }.onSuccess { onMessage(confirmation) }
        },
        capabilities = desktopAppearanceSettingsCapabilities(),
        platformContent = { SkipiSettingsStatusMessage(message) },
    )
}

@Composable
internal fun DesktopLocalProxySettings(
    settings: DesktopAppSettings,
    message: String,
    onBack: () -> Unit,
    onPersist: (DesktopAppSettings, String) -> Unit,
    onClearSystemProxy: (() -> Unit)?,
    contentPadding: PaddingValues,
) {
    val supportsSystemProxy = isDesktopSystemProxySupported()
    val saved = stringResource(Res.string.desktop_settings_local_proxy_saved)
    val portInvalid = org.jetbrains.compose.resources.stringResource(app.skipi.ui.resources.Res.string.settings_local_proxy_port_invalid)
    val copiedTemplate = org.jetbrains.compose.resources.stringResource(app.skipi.ui.resources.Res.string.settings_local_proxy_copied_toast)
    val generatedToast = org.jetbrains.compose.resources.stringResource(app.skipi.ui.resources.Res.string.settings_local_proxy_generated_toast)
    var feedbackMessage by remember(message) { mutableStateOf(message) }
    var portText by remember(settings.localProxyPortRaw, settings.localProxyPort) {
        mutableStateOf(settings.localProxyPortRaw ?: settings.localProxyPort.toString())
    }
    var httpPortText by remember(settings.localHttpProxyPort) { mutableStateOf(settings.localHttpProxyPort.toString()) }
    val lanAddress = remember { localNetworkIpAddresses().firstOrNull() }

    val socksPortConflict = stringResource(Res.string.desktop_settings_socks_port_conflict)
    val httpPortConflict = stringResource(Res.string.desktop_settings_http_port_conflict)
    val portError = when {
        settings.enableDynamicLocalProxyPort -> null
        !isValidLocalProxyPort(portText) -> portInvalid
        portText.toInt() == settings.localHttpProxyPort -> socksPortConflict
        else -> null
    }
    val httpPortError = when {
        !isValidLocalProxyPort(httpPortText) -> portInvalid
        httpPortText.toInt() == settings.localProxyPort -> httpPortConflict
        else -> null
    }
    // A port is saved a moment after typing stops: every valid prefix of "1080" (1, 10, 108) was saved and asked a
    // running tunnel to reconnect on it.
    val latestSettings by rememberUpdatedState(settings)
    val latestPersist by rememberUpdatedState(onPersist)
    LaunchedEffect(portText) {
        delay(LocalProxyPortCommitDelayMillis)
        latestSettings.withLocalProxyPort(portText)
            ?.takeIf { next -> next != latestSettings }
            ?.let { next -> latestPersist(next, saved) }
    }
    LaunchedEffect(httpPortText) {
        delay(LocalProxyPortCommitDelayMillis)
        latestSettings.withLocalHttpProxyPort(httpPortText)
            ?.takeIf { next -> next != latestSettings }
            ?.let { next -> latestPersist(next, saved) }
    }
    // Leaving the page before the delay ran still saves what was typed.
    val latestPortText by rememberUpdatedState(portText)
    val latestHttpPortText by rememberUpdatedState(httpPortText)
    DisposableEffect(Unit) {
        onDispose {
            var next = latestSettings
            next.withLocalProxyPort(latestPortText)?.let { next = it }
            next.withLocalHttpProxyPort(latestHttpPortText)?.let { next = it }
            if (next != latestSettings) latestPersist(next, saved)
        }
    }
    val displayIp = lanAddress ?: settings.localProxyListenAddress
    val sharedState = settings.toLocalProxySettingsState().copy(
        port = portText,
        httpPort = httpPortText,
        displayIp = displayIp,
        socksEndpoint = "$displayIp:${settings.localProxyPort}",
        httpEndpoint = "$displayIp:${settings.localHttpProxyPort}",
        portError = portError,
        httpPortError = httpPortError.takeIf { settings.httpInboundEnabled() && !settings.enableDynamicLocalProxyPort },
    )

    SkipiLocalProxySettingsScreen(
        state = sharedState,
        labels = rememberLocalProxySettingsLabels(),
        padding = contentPadding,
        isWideScreen = true,
        onBack = onBack,
        onDynamicPortChange = { enabled -> onPersist(settings.copy(enableDynamicLocalProxyPort = enabled), saved) },
        onPortChange = { text -> portText = text },
        onHttpEnabledChange = { enabled -> onPersist(settings.withHttpInbound(enabled), saved) },
        onHttpPortChange = { text -> httpPortText = text },
        onListenAllInterfacesChange = { allow -> onPersist(settings.withListenAllInterfaces(allow), saved) },
        onSocksAuthModeChange = { mode -> onPersist(settings.withSocksAuthMode(mode), saved) },
        onHttpAuthModeChange = { mode -> onPersist(settings.withHttpAuthMode(mode), saved) },
        onSocksCredentialsChange = { username, password -> onPersist(settings.withSocksCredentials(username, password), saved) },
        onHttpCredentialsChange = { username, password -> onPersist(settings.withHttpCredentials(username, password), saved) },
        onGenerateSocksCredentials = { onPersist(settings.withGeneratedSocksCredentials(), generatedToast) },
        onGenerateHttpCredentials = { onPersist(settings.withGeneratedHttpCredentials(), generatedToast) },
        onCopy = { text, label ->
            copyToClipboard(text).fold(
                onSuccess = { feedbackMessage = copiedTemplate.replace("%s", label).replace("%1\$s", label) },
                onFailure = { feedbackMessage = desktopText(Res.string.desktop_settings_copy_failed, label, it.message.orEmpty()) },
            )
        },
        capabilities = desktopLocalProxySettingsCapabilities(),
        // The system proxy points at the HTTP inbound, so it is offered inside the HTTP card, where the inbound is on.
        httpPlatformContent = if (supportsSystemProxy) {
            {
                SettingsSearchAnchor("desktop_settings_use_system_proxy") {
                    SkipiSettingsSwitchRow(
                        title = stringResource(Res.string.desktop_settings_use_system_proxy),
                        icon = Icons.Rounded.Language,
                        summary = stringResource(Res.string.desktop_settings_use_system_proxy_summary),
                        checked = settings.useSystemProxy,
                        onCheckedChange = { enabled -> onPersist(settings.withSystemProxy(enabled, supportsSystemProxy), saved) },
                    )
                }
            }
        } else {
            null
        },
        platformContent = {
            if (supportsSystemProxy && onClearSystemProxy != null) {
                SkipiSettingsGroup(title = stringResource(Res.string.desktop_settings_system_proxy_header)) {
                    SettingsSearchAnchor("desktop_settings_reset_system_proxy") {
                        SkipiSettingsActionRow(
                            title = stringResource(Res.string.desktop_settings_reset_system_proxy),
                            icon = Icons.Rounded.RestartAlt,
                            summary = stringResource(Res.string.desktop_settings_reset_system_proxy_summary),
                            onClick = onClearSystemProxy,
                        )
                    }
                }
            }
            SkipiSettingsStatusMessage(feedbackMessage)
        },
    )
}

@Composable
internal fun DesktopSubscriptionSettings(
    settings: DesktopAppSettings,
    message: String,
    onBack: () -> Unit,
    onPersist: (DesktopAppSettings, String) -> Unit,
    onOpenPingSettings: () -> Unit,
    onOpenUserAgents: () -> Unit,
    contentPadding: PaddingValues,
) {
    var draft by remember(settings) { mutableStateOf(settings) }
    LaunchedEffect(settings) { draft = settings }
    val pingSummary = subscriptionPingSettingsSummary(draft.subscriptionPingUrl, draft.subscriptionPingTimeoutMillis.toString())

    SkipiSubscriptionSettingsScreen(
        state = draft.toSubscriptionSettingsState(pingSummary),
        labels = rememberSubscriptionSettingsLabels(draft.subscriptionUserAgents.size),
        padding = contentPadding,
        isWideScreen = true,
        onBack = onBack,
        onFetchTimeoutChange = { seconds ->
            val next = draft.withSubscriptionSettingsState(draft.toSubscriptionSettingsState(pingSummary).copy(fetchTimeoutSeconds = seconds))
            draft = next
            onPersist(next, desktopText(Res.string.desktop_settings_subscriptions_saved))
        },
        onOpenUserAgents = onOpenUserAgents,
        onDeviceHeadersChange = { enabled ->
            val next = draft.withSubscriptionSettingsState(draft.toSubscriptionSettingsState(pingSummary).copy(deviceHeadersEnabled = enabled))
            draft = next
            onPersist(next, desktopText(Res.string.desktop_settings_subscriptions_saved))
        },
        onExpiryNotificationsChange = { enabled ->
            val next = draft.withSubscriptionSettingsState(draft.toSubscriptionSettingsState(pingSummary).copy(expiryNotificationsEnabled = enabled))
            draft = next
            onPersist(next, desktopText(Res.string.desktop_settings_subscriptions_saved))
        },
        onExpiryRemindersChange = { reminders ->
            val next = draft.withSubscriptionSettingsState(draft.toSubscriptionSettingsState(pingSummary).copy(expiryReminders = reminders))
            draft = next
            onPersist(next, desktopText(Res.string.desktop_settings_subscriptions_saved))
        },
        onOpenPingSettings = onOpenPingSettings,
        capabilities = desktopSubscriptionSettingsCapabilities(),
        platformContent = {
            SkipiSettingsStatusMessage(message)
        },
    )
}

@Composable
internal fun DesktopSubscriptionPingSettings(
    settings: DesktopAppSettings,
    onBack: () -> Unit,
    onPersist: (DesktopAppSettings, String) -> Unit,
    contentPadding: PaddingValues,
) {
    SkipiSubscriptionPingSettingsScreen(
        state = SubscriptionPingPageState(
            mode = settings.subscriptionPingMode,
            concurrency = settings.subscriptionPingConcurrency,
            timeoutMillis = settings.subscriptionPingTimeoutMillis,
            url = settings.subscriptionPingUrl,
        ),
        padding = contentPadding,
        isWideScreen = true,
        onBack = onBack,
        onModeChange = { value -> onPersist(settings.copy(subscriptionPingMode = value), desktopText(Res.string.desktop_settings_ping_saved)) },
        onConcurrencyChange = { value -> onPersist(settings.copy(subscriptionPingConcurrency = value), desktopText(Res.string.desktop_settings_ping_saved)) },
        onTimeoutMillisChange = { value -> onPersist(settings.copy(subscriptionPingTimeoutMillis = value), desktopText(Res.string.desktop_settings_ping_saved)) },
        onUrlChange = { value -> onPersist(settings.copy(subscriptionPingUrl = value.trim()), desktopText(Res.string.desktop_settings_ping_saved)) },
        onPresetSelected = {},
    )
}

@Composable
internal fun DesktopSubscriptionUserAgents(
    settings: DesktopAppSettings,
    onBack: () -> Unit,
    onPersist: (DesktopAppSettings, String) -> Unit,
    contentPadding: PaddingValues,
) {
    SubscriptionUserAgentsScreen(
        state = SubscriptionUserAgentsState(settings.subscriptionUserAgents),
        padding = contentPadding,
        isWideScreen = true,
        onValuesChange = { values ->
            onPersist(settings.copy(subscriptionUserAgents = values), desktopText(Res.string.desktop_settings_user_agents_saved))
        },
        onBack = onBack,
    )
}

@Composable
internal fun DesktopLogsSettings(
    settings: DesktopAppSettings,
    isTunnelRunning: Boolean,
    message: String,
    onBack: () -> Unit,
    onPersist: (DesktopAppSettings, String) -> Unit,
    onMessage: (String) -> Unit,
    onPruneLogs: (Int) -> Unit,
    onOpenCoreLogs: () -> Unit,
    onOpenAccessLogs: () -> Unit,
    contentPadding: PaddingValues,
) {
    val saved = stringResource(Res.string.desktop_settings_logs_saved)
    SkipiLogsSettingsScreen(
        state = LogsSettingsState(
            coreLogLevelIndex = DesktopCoreLogLevels.indexOf(settings.coreLogLevel).coerceAtLeast(0),
            retentionDays = settings.logRetentionDays,
            accessLogEnabled = settings.enableAccessLog,
        ),
        labels = LogsSettingsLabels(
            screenTitle = stringResource(Res.string.settings_category_logs),
            optionsSectionTitle = stringResource(Res.string.settings_logs),
            logLevelTitle = stringResource(Res.string.settings_log_level),
            logLevels = DesktopCoreLogLevels,
            retentionTitle = stringResource(Res.string.settings_log_retention),
            retentionSummary = stringResource(Res.string.settings_log_retention_summary),
            retentionOptions = DesktopLogRetentionDays.map { days -> stringResource(logRetentionLabel(days)) },
            retentionDays = DesktopLogRetentionDays,
            accessLogTitle = stringResource(Res.string.settings_record_access_log),
            viewersSectionTitle = stringResource(Res.string.settings_access_logs),
            coreLogsTitle = stringResource(Res.string.settings_core_logs),
            accessLogsTitle = stringResource(Res.string.settings_access_logs),
            logcatTitle = stringResource(Res.string.settings_logcat),
            feedbackSectionTitle = stringResource(Res.string.settings_feedback),
            bugReportTitle = stringResource(Res.string.about_bug_report),
            bugReportSummary = stringResource(Res.string.about_bug_report_summary),
        ),
        padding = contentPadding,
        isWideScreen = true,
        showAccessLogs = settings.enableAccessLog,
        onBack = onBack,
        onLogLevelChange = { index ->
            DesktopCoreLogLevels.getOrNull(index)?.let { level -> onPersist(settings.copy(coreLogLevel = level), saved) }
        },
        onRetentionDaysChange = { days ->
            onPersist(settings.copy(logRetentionDays = days), saved)
            onPruneLogs(days)
        },
        onAccessLogChange = { enabled -> onPersist(settings.copy(enableAccessLog = enabled), saved) },
        onOpenCoreLogs = onOpenCoreLogs,
        onOpenAccessLogs = onOpenAccessLogs,
        onOpenLogcat = {},
        onOpenBugReport = { browse(SkipiBugReportUri, onMessage) },
        capabilities = desktopLogsSettingsCapabilities(),
        platformContent = {
            DesktopDiagnosticsContent(
                isTunnelRunning = isTunnelRunning,
                onMessage = onMessage,
                message = message,
            )
        },
    )
}

private fun logRetentionLabel(days: Int): StringResource = when (days) {
    1 -> Res.string.settings_log_retention_1_day
    3 -> Res.string.settings_log_retention_3_days
    7 -> Res.string.settings_log_retention_7_days
    14 -> Res.string.settings_log_retention_14_days
    30 -> Res.string.settings_log_retention_30_days
    else -> Res.string.settings_log_retention_unlimited
}

/** How long a local proxy port field waits after the last keystroke before the port is saved. */
private const val LocalProxyPortCommitDelayMillis = 700L

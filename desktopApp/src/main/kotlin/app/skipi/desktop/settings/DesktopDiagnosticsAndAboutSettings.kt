// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.settings.search.SettingsSearchAnchor
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.ContentCopy
import app.ProjectInfo
import app.skipi.ui.resources.common_refresh
import app.skipi.ui.resources.desktop_link_unsupported_scheme
import app.skipi.ui.resources.desktop_open_link_unsupported
import app.skipi.ui.resources.desktop_settings_app_log_header
import app.skipi.ui.resources.desktop_settings_check_app_resources
import app.skipi.ui.resources.desktop_settings_copy_settings_path
import app.skipi.ui.resources.desktop_settings_core_found
import app.skipi.ui.resources.desktop_settings_core_not_found
import app.skipi.ui.resources.desktop_settings_data_dir
import app.skipi.ui.resources.desktop_settings_data_dir_not_found
import app.skipi.ui.resources.desktop_settings_folder_open_failed
import app.skipi.ui.resources.desktop_settings_data_dir_opened
import app.skipi.ui.resources.desktop_settings_data_header
import app.skipi.ui.resources.desktop_settings_folder_open_unsupported
import app.skipi.ui.resources.desktop_settings_hide_log
import app.skipi.ui.resources.desktop_settings_link_open_failed
import app.skipi.ui.resources.desktop_settings_log_empty
import app.skipi.ui.resources.desktop_settings_log_file_size
import app.skipi.ui.resources.desktop_settings_log_not_created
import app.skipi.ui.resources.desktop_settings_logs_folder_opened
import app.skipi.ui.resources.desktop_settings_open_logs_folder
import app.skipi.ui.resources.desktop_settings_path_copied
import app.skipi.ui.resources.desktop_settings_path_copy_failed
import app.skipi.ui.resources.desktop_settings_recheck_runtime
import app.skipi.ui.resources.desktop_settings_recheck_runtime_summary
import app.skipi.ui.resources.desktop_settings_show_recent_log
import app.skipi.ui.resources.desktop_settings_state_header
import app.skipi.ui.resources.desktop_settings_storage_header
import app.skipi.ui.resources.desktop_settings_tunnel_running
import app.skipi.ui.resources.desktop_settings_tunnel_running_summary
import app.skipi.ui.resources.desktop_settings_tunnel_stopped
import app.skipi.ui.resources.desktop_settings_tunnel_stopped_summary
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.app_update_available_title
import app.skipi.ui.resources.app_update_check_failed
import app.skipi.ui.resources.app_update_checking
import app.skipi.ui.resources.app_update_downloading_action
import app.skipi.ui.resources.app_update_already_latest
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.ui.settings.SkipiSettingsActionRow
import app.skipi.ui.settings.SkipiSettingsGroup
import app.skipi.ui.settings.SkipiSettingsInfoRow
import app.skipi.ui.settings.SkipiSettingsStatusMessage
import app.skipi.ui.settings.AboutRuntimeInfo
import app.skipi.ui.settings.AboutSettingsCapabilities
import app.skipi.ui.updater.SkipiAppUpdatesSettingsCard
import features.updater.AppUpdateChannel
import features.updater.AppUpdateState
import features.updater.isTrustedReleaseHost
import app.skipi.ui.settings.SkipiAboutScreen
import app.skipi.ui.settings.SkipiBugReportUri
import app.skipi.ui.settings.SkipiCoreSourceUri
import app.skipi.ui.settings.SkipiSourceUri
import app.skipi.ui.settings.SkipiTelegramChannelUri
import app.skipi.ui.settings.rememberAboutSettingsLabels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.net.URI
import java.nio.file.Files

@Composable
internal fun DesktopDiagnosticsContent(
    isTunnelRunning: Boolean,
    onMessage: (String) -> Unit,
    message: String,
) {
    // Looking for the runtime reads the file system: not on the UI thread.
    var runtimeCheck by remember { mutableStateOf<Result<DesktopCoreRuntime>?>(null) }
    var runtimeCheckVersion by remember { mutableStateOf(0) }
    LaunchedEffect(runtimeCheckVersion) { runtimeCheck = withContext(Dispatchers.IO) { DesktopCoreRuntimes.discover() } }
    val scope = rememberCoroutineScope()
    val settingsPath = remember { DesktopSettingsLibraries.defaultPath() }
    val dataDirectory = remember { settingsPath.parent }
    val runtime = runtimeCheck?.getOrNull()
    var showRecentLogs by remember { mutableStateOf(false) }
    var recentLogs by remember { mutableStateOf<List<String>>(emptyList()) }
    var recentLogsVersion by remember { mutableStateOf(0) }
    // Read off the UI thread, and only while the list is shown.
    LaunchedEffect(showRecentLogs, recentLogsVersion) {
        if (showRecentLogs) recentLogs = withContext(Dispatchers.IO) { DesktopLogger.recentEntries(40) }
    }
    val logFile = remember { DesktopLogger.logFile() }
    val logDir = remember { DesktopLogger.logDirectory() }
    val logSize = remember(logFile) { runCatching { Files.size(logFile) }.getOrNull() }

    SkipiSettingsGroup(title = stringResource(Res.string.desktop_settings_state_header)) {
        SkipiSettingsInfoRow(
            title = if (isTunnelRunning) stringResource(Res.string.desktop_settings_tunnel_running) else stringResource(Res.string.desktop_settings_tunnel_stopped),
            summary = if (isTunnelRunning) {
                stringResource(Res.string.desktop_settings_tunnel_running_summary)
            } else {
                stringResource(Res.string.desktop_settings_tunnel_stopped_summary)
            },
        )
        runtimeCheck?.let { check ->
            SkipiSettingsInfoRow(
                title = if (runtime != null) stringResource(Res.string.desktop_settings_core_found) else stringResource(Res.string.desktop_settings_core_not_found),
                summary = runtime?.directory?.toString()
                    ?: check.exceptionOrNull()?.message.orEmpty().ifBlank { stringResource(Res.string.desktop_settings_check_app_resources) },
            )
        }
        SettingsSearchAnchor("desktop_settings_recheck_runtime") {
            SkipiSettingsActionRow(
                title = stringResource(Res.string.desktop_settings_recheck_runtime),
                icon = Icons.Rounded.Refresh,
                summary = stringResource(Res.string.desktop_settings_recheck_runtime_summary),
                onClick = { runtimeCheckVersion += 1 },
            )
        }
    }
    SkipiSettingsGroup(title = stringResource(Res.string.desktop_settings_app_log_header)) {
        SettingsSearchAnchor("desktop_settings_open_logs_folder") {
            SkipiSettingsActionRow(
                title = stringResource(Res.string.desktop_settings_open_logs_folder),
                icon = Icons.Rounded.FolderOpen,
                summary = logDir.toString(),
                onClick = {
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { openDirectory(logDir) }
                        onMessage(result.fold({ desktopText(Res.string.desktop_settings_logs_folder_opened) }, { desktopText(Res.string.desktop_settings_folder_open_failed, it.message.orEmpty()) }))
                    }
                },
            )
        }
        SettingsSearchAnchor("desktop_settings_show_recent_log") {
            SkipiSettingsActionRow(
                title = if (showRecentLogs) stringResource(Res.string.desktop_settings_hide_log) else stringResource(Res.string.desktop_settings_show_recent_log),
                summary = logSize?.let { stringResource(Res.string.desktop_settings_log_file_size, it) } ?: stringResource(Res.string.desktop_settings_log_not_created),
                onClick = {
                    showRecentLogs = !showRecentLogs
                },
            )
        }
        if (showRecentLogs) {
            Text(
                text = recentLogs.ifEmpty { listOf(stringResource(Res.string.desktop_settings_log_empty)) }.joinToString("\n"),
                fontSize = 11.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            SkipiSettingsActionRow(
                title = stringResource(Res.string.common_refresh),
                icon = Icons.Rounded.Refresh,
                summary = "",
                onClick = { recentLogsVersion += 1 },
            )
        }
    }
    SkipiSettingsGroup(title = stringResource(Res.string.desktop_settings_data_header)) {
        SettingsSearchAnchor("desktop_settings_data_dir") {
            SkipiSettingsActionRow(
                title = stringResource(Res.string.desktop_settings_data_dir),
                icon = Icons.Rounded.Folder,
                summary = dataDirectory?.toString().orEmpty(),
                onClick = {
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { dataDirectory?.let(::openDirectory) }
                            ?: Result.failure(IllegalStateException(desktopText(Res.string.desktop_settings_data_dir_not_found)))
                        onMessage(result.fold({ desktopText(Res.string.desktop_settings_data_dir_opened) }, { desktopText(Res.string.desktop_settings_folder_open_failed, it.message.orEmpty()) }))
                    }
                },
            )
        }
        SettingsSearchAnchor("desktop_settings_copy_settings_path") {
            SkipiSettingsActionRow(
                title = stringResource(Res.string.desktop_settings_copy_settings_path),
                icon = Icons.Rounded.ContentCopy,
                summary = settingsPath.toString(),
                onClick = {
                    copyToClipboard(settingsPath.toString()).fold(
                        onSuccess = { onMessage(desktopText(Res.string.desktop_settings_path_copied)) },
                        onFailure = { onMessage(desktopText(Res.string.desktop_settings_path_copy_failed, it.message.orEmpty())) },
                    )
                },
            )
        }
    }
    SkipiSettingsStatusMessage(message)
}

@Composable
internal fun DesktopAboutSettings(
    settings: DesktopAppSettings,
    appUpdateState: AppUpdateState,
    onCheckForAppUpdate: suspend () -> DesktopAppUpdateCheck,
    onAppUpdateAction: () -> Unit,
    onAutoCheckChange: (Boolean) -> Unit,
    onUpdateChannelChange: (AppUpdateChannel) -> Unit,
    onBack: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onMessage: (String) -> Unit,
    message: String,
    contentPadding: PaddingValues,
) {
    val settingsPath = remember { DesktopSettingsLibraries.defaultPath() }
    SkipiAboutScreen(
        labels = rememberAboutSettingsLabels(),
        runtime = AboutRuntimeInfo(
            appName = ProjectInfo.PROJECT_NAME,
            appVersion = "${ProjectInfo.VERSION_NAME} (${ProjectInfo.VERSION_CODE})",
            skipiCoreVersion = ProjectInfo.SKIPI_CORE_VERSION,
            xrayCoreVersion = ProjectInfo.XRAY_CORE_VERSION,
            hevTunnelVersion = "",
            showNetMerge = true,
        ),
        padding = contentPadding,
        isWideScreen = true,
        onBack = onBack,
        onOpenCoreInfo = { browse(SkipiCoreSourceUri, onMessage) },
        onReplayOnboarding = onReplayOnboarding,
        onOpenTelegram = { browse(SkipiTelegramChannelUri, onMessage) },
        onOpenBugReport = { browse(SkipiBugReportUri, onMessage) },
        onOpenSource = { browse(SkipiSourceUri, onMessage) },
        updatesContent = {
            val scope = rememberCoroutineScope()
            var checking by remember { mutableStateOf(false) }
            var result by remember { mutableStateOf<DesktopAppUpdateCheck?>(null) }
            val checkingText = org.jetbrains.compose.resources.stringResource(app.skipi.ui.resources.Res.string.app_update_checking)
            val latestText = org.jetbrains.compose.resources.stringResource(app.skipi.ui.resources.Res.string.app_update_already_latest)
            val failedText = org.jetbrains.compose.resources.stringResource(app.skipi.ui.resources.Res.string.app_update_check_failed)
            val availableText = org.jetbrains.compose.resources.stringResource(app.skipi.ui.resources.Res.string.app_update_available_title)
            val downloadingText = org.jetbrains.compose.resources.stringResource(app.skipi.ui.resources.Res.string.app_update_downloading_action)
            val installedPackage = remember { detectDesktopUpdatePackage(DesktopRuntimeFacts.current()) }
            val known0 = appUpdateState.availableUpdate
            val actionText = known0?.let { desktopUpdateActionLabel(it, appUpdateState.status == features.updater.AppUpdateDownloadStatus.READY_TO_INSTALL, installedPackage) }
            SkipiAppUpdatesSettingsCard(
                autoCheckEnabled = settings.autoCheckAppUpdates,
                onAutoCheckChange = onAutoCheckChange,
                nightInstallEnabled = null,
                onNightInstallChange = {},
                channel = settings.appUpdateChannel,
                onChannelChange = { channel ->
                    result = null
                    onUpdateChannelChange(channel)
                },
                checkSummary = when {
                    checking -> checkingText
                    known0 != null -> when (appUpdateState.status) {
                        features.updater.AppUpdateDownloadStatus.QUEUED,
                        features.updater.AppUpdateDownloadStatus.DOWNLOADING -> {
                            val percent = if (appUpdateState.totalBytes > 0L) " ${appUpdateState.downloadedBytes * 100 / appUpdateState.totalBytes}%" else ""
                            "$downloadingText$percent"
                        }
                        features.updater.AppUpdateDownloadStatus.FAILED ->
                            "$availableText v${known0.versionName}: ${appUpdateState.error.orEmpty()}"
                        else -> "$availableText v${known0.versionName} · $actionText"
                    }
                    result == DesktopAppUpdateCheck.UpToDate -> latestText
                    result == DesktopAppUpdateCheck.Failed -> failedText
                    else -> null
                },
                onCheckNow = {
                    val known = appUpdateState.availableUpdate
                    if (known != null) {
                        onAppUpdateAction()
                    } else if (!checking) {
                        checking = true
                        scope.launch {
                            result = onCheckForAppUpdate()
                            checking = false
                        }
                    }
                },
            )
        },
        capabilities = AboutSettingsCapabilities(),
        platformContent = {
            SkipiSettingsGroup(title = stringResource(Res.string.desktop_settings_storage_header)) {
                SkipiSettingsInfoRow(stringResource(Res.string.desktop_settings_storage_header), settingsPath.toString())
            }
            SkipiSettingsStatusMessage(message)
        },
    )
}

internal fun browse(uri: String, onMessage: (String) -> Unit, open: (URI) -> Unit = ::openInSystemBrowser) {
    runCatching { open(requireSafeDesktopExternalUri(uri)) }
        .onFailure { onMessage(desktopText(Res.string.desktop_settings_link_open_failed, it.message.orEmpty())) }
}

/** [browse] for an address taken from a release manifest: it must also be on GitHub. */
internal fun browseReleasePage(url: String, onMessage: (String) -> Unit, open: (URI) -> Unit = ::openInSystemBrowser) {
    browse(url, onMessage) { uri ->
        require(isTrustedReleaseHost(uri)) { desktopText(Res.string.desktop_link_unsupported_scheme) }
        open(uri)
    }
}

private fun openInSystemBrowser(uri: URI) {
    check(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
        desktopText(Res.string.desktop_open_link_unsupported)
    }
    Desktop.getDesktop().browse(uri)
}

private fun openDirectory(path: java.nio.file.Path): Result<Unit> = runCatching {
    Files.createDirectories(path)
    check(Desktop.isDesktopSupported()) { desktopText(Res.string.desktop_settings_folder_open_unsupported) }
    Desktop.getDesktop().open(path.toFile())
}

internal fun copyToClipboard(value: String): Result<Unit> = runCatching {
    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(value), null)
}

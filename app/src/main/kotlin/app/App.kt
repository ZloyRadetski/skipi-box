// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.effects.ProxyStatusSynchronizer
import app.effects.LauncherIconSynchronizer
import app.effects.ResourceFileSynchronizer
import features.logs.AndroidAccessLogRepository
import features.logs.AndroidCoreLogRepository
import features.logs.AndroidLogcatRepository
import data.backup.AppBackupUseCase
import engine.proxy.AndroidProxyEngine
import engine.proxy.latency.AndroidProxyLatencyTester
import features.proxy.server.usecase.ProxyServerImportFileUseCase
import features.proxy.server.usecase.ProxyServiceUseCase
import features.proxy.server.usecase.AndroidTunnelController
import features.proxy.server.usecase.AndroidTunnelRuntimeController
import app.skipi.app.store.SharedApplicationAction
import features.config.withConfigProxyGroupsReflected
import features.resources.ResourceFileUpdateCoordinator
import features.resources.ResourceFileUpdateRequest
import features.resources.ResourceFileUseCase
import features.resources.runtime.ResourceFileDownloadCancellation
import features.settings.locale.ProvideAppLanguage
import features.settings.locale.RecreateActivityOnAppLanguageChange
import system.AndroidPackageProvider
import system.AndroidUserSpaceProvider
import app.skipi.ui.feedback.LocalTipNotifier
import app.skipi.ui.feedback.TipNotifier
import ui.AppTheme
import ui.background.AppSeasonalDecoration
import ui.feedback.AndroidToastTipNotifier
import ui.feedback.AppHapticFeedback
import ui.feedback.ComposeAppHapticFeedback
import ui.feedback.LocalAppHaptics
import ui.keyColorFor
import kotlinx.coroutines.launch

@Composable
fun App(
    padding: PaddingValues = PaddingValues(0.dp),
    qrCodeScanner: suspend () -> String?,
    resourceFilePicker: suspend () -> Uri?,
    photoFilePicker: suspend () -> Uri? = { null },
    logFileCreator: suspend (String) -> Uri?,
    requestVpnPermission: suspend (Intent) -> Boolean,
    requestWifiSsidPermission: suspend () -> Boolean = { false },
) {
    val notificationScope = rememberCoroutineScope()
    val appContext = LocalContext.current.applicationContext
    val systemUiSnapshot = appContext.currentSystemUiSnapshot()
    val application = appContext as SkipiApplication
    val appScope = application.appScope
    val userSpaces = remember(appContext) {
        AndroidUserSpaceProvider(context = appContext)
    }
    val packageCatalog = remember(appContext) {
        AndroidPackageProvider(context = appContext)
    }
    val resourceFileUseCase = remember(appContext, resourceFilePicker) {
        ResourceFileUseCase(
            context = appContext,
            resourceFilePicker = resourceFilePicker,
        )
    }
    val resourceFileUpdateCoordinator = remember(appScope, resourceFileUseCase) {
        ResourceFileUpdateCoordinator(
            scope = appScope,
            execute = { request, onTargetFinished ->
                when (request) {
                    is ResourceFileUpdateRequest.BuiltIn -> resourceFileUseCase.update(
                        scope = request.scope,
                        kind = request.kind,
                        source = request.source,
                        options = request.options,
                        customResourceFiles = request.customResourceFiles,
                        onTargetFinished = onTargetFinished,
                    )
                    is ResourceFileUpdateRequest.Custom -> resourceFileUseCase.updateCustom(
                        scope = request.scope,
                        customFile = request.file,
                        options = request.options,
                        customResourceFiles = request.customResourceFiles,
                        onTargetFinished = onTargetFinished,
                    )
                    is ResourceFileUpdateRequest.All -> resourceFileUseCase.update(
                        scope = request.scope,
                        source = request.source,
                        options = request.options,
                        customResourceFiles = request.customResourceFiles,
                        onTargetFinished = onTargetFinished,
                    )
                }
            },
            cancelRunning = ResourceFileDownloadCancellation::cancel,
        )
    }
    val appBackupUseCase = remember(appContext, resourceFilePicker, logFileCreator) {
        AppBackupUseCase(
            context = appContext,
            filePicker = resourceFilePicker,
            fileCreator = logFileCreator,
        )
    }
    val subscriptionFetcher = remember(application) { application.subscriptionFetcher }
    val appUpdateCheckCoordinator = remember(application) { application.appUpdateCheckCoordinator }
    val appUpdateDownloadCoordinator = remember(application) { application.appUpdateDownloadCoordinator }
    val qrScanner = remember(qrCodeScanner) { qrCodeScanner }
    val proxyServerImportFileUseCase = remember(appContext, resourceFilePicker) {
        ProxyServerImportFileUseCase(
            context = appContext,
            filePicker = resourceFilePicker,
        )
    }
    val proxyLatencyTester = remember(appContext) {
        AndroidProxyLatencyTester(appContext)
    }
    val proxyEngine = remember(appContext) {
        AndroidProxyEngine(
            context = appContext,
            requestVpnPermission = requestVpnPermission,
        )
    }
    val proxyServiceUseCase = remember(proxyEngine) {
        ProxyServiceUseCase(proxyEngine)
    }
    val stateStore = remember(application) { application.stateStore }
    val appRepositories = remember(stateStore) { stateStore.appRepositories }
    val runtimeStateRepository = remember(stateStore) { stateStore.runtimeStateRepository }
    val sharedApplicationStore = remember(stateStore) { stateStore.sharedApplicationStore }
    val updateAppState: ((AppState) -> AppState) -> Unit = remember(stateStore, sharedApplicationStore) {
        { transform ->
            val previous = stateStore.currentState
            stateStore.update(transform)
            val current = stateStore.currentState
            if (previous.trafficConfigs != current.trafficConfigs ||
                previous.activeTrafficConfigId != current.activeTrafficConfigId
            ) {
                sharedApplicationStore.dispatch(
                    SharedApplicationAction.UpdateProxyCatalog { catalog ->
                        stateStore.currentState.withConfigProxyGroupsReflected(catalog)
                    },
                )
            }
        }
    }
    val tunnelController = remember(
        appContext,
        proxyEngine,
        proxyServiceUseCase,
        stateStore,
        updateAppState,
        runtimeStateRepository,
    ) {
        AndroidTunnelRuntimeController(
            controller = AndroidTunnelController.forApp(
                context = appContext,
                proxyEngine = proxyEngine,
                proxyServiceUseCase = proxyServiceUseCase,
                readState = { stateStore.state.value },
                updateState = updateAppState,
            ),
            runtimeStateRepository = runtimeStateRepository,
        )
    }
    val tipNotifier = remember(appContext) { AndroidToastTipNotifier(appContext) }
    val haptics = remember(appContext) {
        AppHapticFeedback(appContext) { stateStore.currentState.enableHaptics }
    }
    val composeHaptics = remember(haptics) { ComposeAppHapticFeedback(haptics) }
    val services = remember(
        appScope,
        proxyEngine,
        userSpaces,
        packageCatalog,
        resourceFileUseCase,
        resourceFileUpdateCoordinator,
        appBackupUseCase,
        subscriptionFetcher,
        appUpdateCheckCoordinator,
        appUpdateDownloadCoordinator,
        qrScanner,
        proxyServerImportFileUseCase,
        proxyLatencyTester,
        proxyServiceUseCase,
        tunnelController,
        appRepositories,
        sharedApplicationStore,
        tipNotifier,
        logFileCreator,
        requestVpnPermission,
        requestWifiSsidPermission,
        photoFilePicker,
    ) {
        AppServices(
            appScope = appScope,
            proxyEngine = proxyEngine,
            userSpaces = userSpaces,
            packageCatalog = packageCatalog,
            resourceFileUseCase = resourceFileUseCase,
            resourceFileUpdateCoordinator = resourceFileUpdateCoordinator,
            appBackupUseCase = appBackupUseCase,
            subscriptionFetcher = subscriptionFetcher,
            appUpdateCheckCoordinator = appUpdateCheckCoordinator,
            appUpdateDownloadCoordinator = appUpdateDownloadCoordinator,
            qrScanner = qrScanner,
            proxyServerImportFileUseCase = proxyServerImportFileUseCase,
            proxyLatencyTester = proxyLatencyTester,
            proxyServiceUseCase = proxyServiceUseCase,
            tunnelController = tunnelController,
            appRepositories = appRepositories,
            sharedApplicationStore = sharedApplicationStore,
            tipNotifier = tipNotifier,
            logFileCreator = logFileCreator,
            coreLogRepository = AndroidCoreLogRepository,
            accessLogRepository = AndroidAccessLogRepository,
            logcatRepository = AndroidLogcatRepository,
            requestVpnPermission = requestVpnPermission,
            requestWifiSsidPermission = requestWifiSsidPermission,
            photoFilePicker = photoFilePicker,
        )
    }
    val chromeState by stateStore.collectAppChromeState()
    val keyColor = keyColorFor(chromeState.seedIndex, chromeState.customMaterialYouSeed)
    RecreateActivityOnAppLanguageChange(languageMode = chromeState.languageMode)
    ProxyStatusSynchronizer(
        stateStore = stateStore,
        proxyEngine = proxyEngine,
        updateAppState = updateAppState,
    )
    ResourceFileSynchronizer(
        resourceFileUseCase = resourceFileUseCase,
        stateStore = stateStore,
    )
    LauncherIconSynchronizer(
        context = appContext,
        stateStore = stateStore,
    )

    ProvideAppLanguage(
        languageMode = chromeState.languageMode,
        systemLocale = systemUiSnapshot.locale,
    ) {
        AppTheme(
            colorMode = chromeState.colorMode,
            fontFamilyMode = chromeState.fontFamilyMode,
            fontSizeMode = chromeState.fontSizeMode,
            fontWeightMode = chromeState.fontWeightMode,
            enableMaterialYou = chromeState.enableMaterialYou,
            keyColor = keyColor,
            enableCustomColors = chromeState.enableCustomColors,
            customAccentColor = chromeState.customAccentColor?.let { Color(it) },
            customBackgroundColor = chromeState.customBackgroundColor?.let { Color(it) },
            customSurfaceColor = chromeState.customSurfaceColor?.let { Color(it) },
            customSurfaceVariantColor = chromeState.customSurfaceVariantColor?.let { Color(it) },
            customTextColor = chromeState.customTextColor?.let { Color(it) },
            customTextSecondaryColor = chromeState.customTextSecondaryColor?.let { Color(it) },
            backgroundStyle = chromeState.backgroundStyle,
            systemDark = systemUiSnapshot.isDark,
        ) {
            CompositionLocalProvider(
                LocalAppStateStore provides stateStore,
                LocalAppChromeState provides chromeState,
                app.skipi.ui.components.LocalConfirmDeletion provides chromeState.enableDeletionConfirmation,
                LocalUpdateAppState provides updateAppState,
                LocalAppServices provides services,
                LocalAppHaptics provides haptics,
                LocalHapticFeedback provides composeHaptics,
                LocalTipNotifier provides remember(tipNotifier, notificationScope) {
                    TipNotifier { message -> notificationScope.launch { tipNotifier.show(message) } }
                },
            ) {
                app.skipi.ui.settings.ProvideIconColor(app.skipi.ui.theme.customColorIfEnabled(chromeState.customCategoryIconGlyphColor, chromeState.enableCustomColors)) {
                    // Every page draws its own background; the holiday decoration is one for all of them.
                    AppSeasonalDecoration {
                        AppContent(padding = padding)
                    }
                }
            }
        }
    }
}

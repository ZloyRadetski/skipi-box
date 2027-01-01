// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.runtime.Composable
import app.skipi.ui.onboarding.OnboardingAccentColors
import app.skipi.ui.onboarding.onboardingAccentIndex
import app.skipi.ui.onboarding.OnboardingAppearance
import app.skipi.ui.onboarding.OnboardingBottomBarSize
import app.skipi.ui.onboarding.OnboardingImportResult
import app.skipi.ui.onboarding.OnboardingLanguage
import app.skipi.ui.onboarding.SkipiOnboardingActions
import app.skipi.ui.onboarding.SkipiOnboardingScreen
import app.skipi.ui.onboarding.SkipiOnboardingState
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.onboarding_clipboard_empty
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection

/** Android's first-run flow minus the options Desktop has no equivalent for. */
internal fun DesktopAppSettings.toOnboardingState(serverCount: Int) = SkipiOnboardingState(
    language = when (languageTag?.substringBefore('-')?.lowercase()) {
        "en" -> OnboardingLanguage.English
        "zh" -> OnboardingLanguage.Chinese
        "ru" -> OnboardingLanguage.Russian
        "fa" -> OnboardingLanguage.Persian
        else -> OnboardingLanguage.FollowSystem
    },
    appearance = when (themeMode) {
        DesktopThemeMode.Light -> OnboardingAppearance.Light
        DesktopThemeMode.Dark -> OnboardingAppearance.Dark
        DesktopThemeMode.Amoled -> OnboardingAppearance.Amoled
        DesktopThemeMode.System -> OnboardingAppearance.System
        else -> OnboardingAppearance.Other
    },
    bottomBarSize = when (bottomBarSize ?: 1) {
        0 -> OnboardingBottomBarSize.Small
        1 -> OnboardingBottomBarSize.Medium
        else -> OnboardingBottomBarSize.Large
    },
    proxyServerCount = serverCount,
    showPermissionsStep = false,
    qrScanAvailable = false,
    showSystemAppearance = true,
    accentSeedIndex = onboardingAccentIndex(systemAccent = dynamicColors, customAccent = customAccentColor.takeIf { customColorsEnabled }),
)

/** Index 0 is the system accent; any other index is a plain accent colour. */
internal fun DesktopAppSettings.withOnboardingAccent(index: Int): DesktopAppSettings =
    if (index <= 0) {
        copy(dynamicColors = true, seedIndex = 0, customAccentColor = null)
    } else {
        copy(dynamicColors = false, seedIndex = 0, customColorsEnabled = true, customAccentColor = OnboardingAccentColors[index - 1])
    }

internal fun DesktopAppSettings.withOnboardingAppearance(appearance: OnboardingAppearance): DesktopAppSettings =
    copy(
        themeMode = when (appearance) {
            OnboardingAppearance.Light -> DesktopThemeMode.Light
            OnboardingAppearance.Amoled -> DesktopThemeMode.Amoled
            OnboardingAppearance.System -> DesktopThemeMode.System
            OnboardingAppearance.Dark, OnboardingAppearance.Other -> DesktopThemeMode.Dark
        },
    )

internal fun DesktopAppSettings.withOnboardingLanguage(language: OnboardingLanguage): DesktopAppSettings =
    copy(
        languageTag = when (language) {
            OnboardingLanguage.English -> "en"
            OnboardingLanguage.Chinese -> "zh"
            OnboardingLanguage.Russian -> "ru"
            OnboardingLanguage.Persian -> "fa"
            OnboardingLanguage.FollowSystem -> null
        },
    )

internal fun DesktopAppSettings.withOnboardingBottomBarSize(size: OnboardingBottomBarSize): DesktopAppSettings =
    copy(
        bottomBarSize = when (size) {
            OnboardingBottomBarSize.Small -> 0
            OnboardingBottomBarSize.Medium -> 1
            OnboardingBottomBarSize.Large -> 2
        },
    )

internal fun DesktopAppSettings.withOnboardingCompleted(): DesktopAppSettings = copy(onboardingCompleted = true)

@Composable
internal fun DesktopOnboardingScreen(
    settings: DesktopAppSettings,
    serverCount: Int,
    onSettingsChange: (DesktopAppSettings) -> Unit,
    onImportText: suspend (String, Boolean) -> OnboardingImportResult?,
    onFinish: () -> Unit,
) {
    SkipiOnboardingScreen(
        state = settings.toOnboardingState(serverCount),
        actions = SkipiOnboardingActions(
            onFinish = onFinish,
            onLanguageSelected = { onSettingsChange(settings.withOnboardingLanguage(it)) },
            onAppearanceSelected = { onSettingsChange(settings.withOnboardingAppearance(it)) },
            onAccentSelected = { onSettingsChange(settings.withOnboardingAccent(it)) },
            onBottomBarSizeSelected = { onSettingsChange(settings.withOnboardingBottomBarSize(it)) },
            // The onboarding page has no status line, so a refused link is only logged.
            onOpenTelegram = { url -> browse(url, onMessage = { DesktopLogger.warn("Onboarding", it) }) },
            onCopyTelegram = { url, _ ->
                runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(url), null) }
            },
            onRequestVpnPermission = {},
            onRequestNotificationPermission = {},
            onRequestBatteryPermission = {},
            onReadClipboard = {
                runCatching {
                    Toolkit.getDefaultToolkit().systemClipboard.getData(DataFlavor.stringFlavor) as? String
                }.getOrNull()
            },
            onImportText = onImportText,
            onScanQr = { null },
        ),
    )
}

/** Imports what was pasted on the welcome screen and reads back from the libraries what came of it. */
internal suspend fun importOnDesktopOnboarding(
    text: String,
    explicit: Boolean,
    install: suspend (DesktopSubscriptionInstallUri) -> Result<String>,
    importText: suspend (String) -> Result<String>,
    readServers: () -> DesktopServerLibrary,
    readSubscriptions: () -> DesktopSubscriptionLibrary,
): OnboardingImportResult? {
    val trimmed = text.trim()
    val nothingToImport = OnboardingImportResult.Failed(desktopText(Res.string.onboarding_clipboard_empty))
    if (trimmed.isEmpty()) return nothingToImport.takeIf { explicit }
    val subscription = trimmed.toDesktopSubscriptionInstallClipboardUriOrNull()
    val subscriptionIdsBefore = readSubscriptions().subscriptions.mapTo(mutableSetOf()) { it.id }
    val serverIdsBefore = readServers().servers.mapTo(mutableSetOf()) { it.id }
    val message = (if (subscription != null) install(subscription) else importText(trimmed))
        .getOrElse { error -> return OnboardingImportResult.Failed(error.message ?: nothingToImport.message) }
    if (subscription != null) {
        // A subscription may have moved to another address during the refresh, so a new one is found by its id.
        val record = readSubscriptions().subscriptions.let { all ->
            all.firstOrNull { it.id !in subscriptionIdsBefore } ?: all.firstOrNull { it.url == subscription.url }
        }
        val serverCount = readServers().servers.count { it.subscriptionId != null && it.subscriptionId == record?.id }
        // The subscription is kept even when it could not be loaded: the message then says why there are no servers.
        return if (record == null || serverCount == 0) {
            OnboardingImportResult.Failed(message)
        } else {
            OnboardingImportResult.Subscription(record.name, serverCount)
        }
    }
    val added = readServers().servers.filter { it.id !in serverIdsBefore }
    return if (added.isEmpty()) {
        OnboardingImportResult.Failed(message)
    } else {
        OnboardingImportResult.Servers(added.map { it.decode().getOrNull()?.getInfo()?.remarks.orEmpty() })
    }
}

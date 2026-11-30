// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import app.skipi.app.model.PersistedSettings
import app.skipi.app.model.languageModeOfTag
import app.skipi.app.model.languageTagOfMode

/** The general screen's choices that only one client keeps; the other leaves the defaults and does not show them. */
data class GeneralHostSettings(
    val enableTrafficStatsNotification: Boolean = false,
    val trafficStatsNotificationRefreshIntervalSeconds: Int = GeneralSettingsValues.MinTrafficRefreshSeconds,
    val enableResourceFileNotifications: Boolean = false,
    val closeToBackground: Boolean = false,
    val graphicsAcceleration: Boolean = true,
)

/** The general screen's state for stored settings. */
fun PersistedSettings.toGeneralSettingsState(host: GeneralHostSettings = GeneralHostSettings()): GeneralSettingsState {
    val externalControl = application.externalControlEnabled ?: false
    return GeneralSettingsState(
        languageMode = languageModeOfTag(application.languageTag),
        enableHaptics = application.hapticsEnabled,
        enableTrafficStatsNotification = host.enableTrafficStatsNotification,
        trafficStatsNotificationRefreshIntervalSeconds = host.trafficStatsNotificationRefreshIntervalSeconds,
        enableResourceFileNotifications = host.enableResourceFileNotifications,
        enableDeletionConfirmation = home.confirmDeletion,
        enableBroadcastControl = externalControl,
        closeToBackground = host.closeToBackground,
        graphicsAcceleration = host.graphicsAcceleration,
        enableExternalControl = externalControl,
    )
}

/**
 * The stored settings with the general screen's shared choices written in; the client keeps [GeneralHostSettings]
 * itself. A choice the screen did not change keeps its stored form.
 */
fun PersistedSettings.withGeneralSettingsState(state: GeneralSettingsState): PersistedSettings {
    val shown = toGeneralSettingsState()
    // Android shows the switch for broadcasts and Desktop the one for links; both stand for the same setting.
    val externalControl = when {
        state.enableBroadcastControl != shown.enableBroadcastControl -> state.enableBroadcastControl
        state.enableExternalControl != shown.enableExternalControl -> state.enableExternalControl
        else -> application.externalControlEnabled
    }
    return copy(
        application = application.copy(
            languageTag = if (state.languageMode == shown.languageMode) {
                application.languageTag
            } else {
                languageTagOfMode(state.languageMode)
            },
            hapticsEnabled = state.enableHaptics,
            externalControlEnabled = externalControl,
        ),
        home = home.copy(confirmDeletion = state.enableDeletionConfirmation),
    )
}

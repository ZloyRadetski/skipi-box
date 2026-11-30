// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import app.skipi.app.model.ApplicationPreferences
import app.skipi.app.model.HomeDisplaySettings
import app.skipi.app.model.PersistedSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GeneralStateMappingTest {
    private val stored = PersistedSettings(
        application = ApplicationPreferences(languageTag = "ru-RU", hapticsEnabled = false, externalControlEnabled = true),
        home = HomeDisplaySettings(confirmDeletion = false),
    )

    @Test
    fun theScreenShowsTheStoredChoicesAndThoseOnlyTheClientKeeps() {
        val host = GeneralHostSettings(
            enableTrafficStatsNotification = true,
            trafficStatsNotificationRefreshIntervalSeconds = 4,
            enableResourceFileNotifications = true,
            closeToBackground = true,
            graphicsAcceleration = false,
        )

        assertEquals(
            GeneralSettingsState(
                languageMode = GeneralSettingsValues.LanguageRussian,
                enableHaptics = false,
                enableTrafficStatsNotification = true,
                trafficStatsNotificationRefreshIntervalSeconds = 4,
                enableResourceFileNotifications = true,
                enableDeletionConfirmation = false,
                enableBroadcastControl = true,
                closeToBackground = true,
                graphicsAcceleration = false,
                enableExternalControl = true,
            ),
            stored.toGeneralSettingsState(host),
        )
    }

    @Test
    fun externalControlNeverStatedIsOff() {
        val state = PersistedSettings().toGeneralSettingsState()

        assertEquals(false, state.enableExternalControl)
        assertEquals(false, state.enableBroadcastControl)
    }

    @Test
    fun unchangedChoicesLeaveTheStoredSettingsAsTheyWere() {
        // The tag carries a region the language mode cannot express.
        assertEquals(stored, stored.withGeneralSettingsState(stored.toGeneralSettingsState()))
    }

    @Test
    fun changedChoicesAreWritten() {
        val state = stored.toGeneralSettingsState()

        val written = stored.withGeneralSettingsState(
            state.copy(languageMode = GeneralSettingsValues.LanguageSystem, enableHaptics = true, enableDeletionConfirmation = true),
        )

        assertNull(written.application.languageTag)
        assertEquals(true, written.application.hapticsEnabled)
        assertEquals(true, written.home.confirmDeletion)
        assertEquals(true, written.application.externalControlEnabled)
    }

    @Test
    fun eitherExternalControlSwitchWritesTheOneSetting() {
        val state = stored.toGeneralSettingsState()

        val byBroadcast = stored.withGeneralSettingsState(state.copy(enableBroadcastControl = false))
        val byLinks = stored.withGeneralSettingsState(state.copy(enableExternalControl = false))

        assertEquals(false, byBroadcast.application.externalControlEnabled)
        assertEquals(false, byLinks.application.externalControlEnabled)
    }
}

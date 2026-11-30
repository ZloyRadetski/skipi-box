// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import app.AppState
import app.skipi.app.model.AppUpdatePreferences
import app.skipi.app.model.PersistedSettings
import data.repository.applyPersistedSettings
import data.repository.toPersistedSettings
import features.updater.AppUpdateChannel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** External control and the update settings travel through PersistedSettings. */
class UpdateAndControlPersistenceTest {
    private val otherChannel = AppUpdateChannel.entries.first { it != AppUpdateChannel.Stable }
    private val configured = AppState(
        enableBroadcastControl = true,
        appUpdateChannel = otherChannel,
        autoInstallAppUpdatesAtNight = false,
        updateAppViaProxy = false,
    )

    @Test
    fun theSettingsCarryExternalControlAndUpdates() {
        val persisted = configured.toPersistedSettings()

        assertEquals(true, persisted.application.externalControlEnabled)
        assertEquals(AppUpdatePreferences(otherChannel, autoInstallAtNight = false, viaProxy = false), persisted.updates)
    }

    @Test
    fun applyingTheSettingsRestoresThem() {
        val restored = AppState().applyPersistedSettings(configured.toPersistedSettings())

        assertEquals(configured.fields(), restored.fields())
    }

    @Test
    fun recordsWrittenBeforeTheyExistedKeepTheStateValues() {
        val restored = configured.applyPersistedSettings(PersistedSettings())

        assertEquals(configured.fields(), restored.fields())
    }

    @Test
    fun leavingAChannelDropsTheOfferFoundOnIt() {
        val offered = AppState(appUpdateChannel = otherChannel, appUpdateApkFilePath = "downloaded.apk")
        val persisted = offered.toPersistedSettings()

        val restored = offered.applyPersistedSettings(
            persisted.copy(updates = persisted.updates?.copy(channel = AppUpdateChannel.Stable)),
        )

        assertEquals(AppUpdateChannel.Stable, restored.appUpdateChannel)
        assertNull(restored.appUpdateApkFilePath)
    }

    @Test
    fun keepingTheChannelKeepsTheOffer() {
        val offered = AppState(appUpdateChannel = otherChannel, appUpdateApkFilePath = "downloaded.apk")

        val restored = offered.applyPersistedSettings(offered.toPersistedSettings())

        assertEquals("downloaded.apk", restored.appUpdateApkFilePath)
    }

    private fun AppState.fields() =
        listOf(enableBroadcastControl, appUpdateChannel, autoInstallAppUpdatesAtNight, updateAppViaProxy)
}

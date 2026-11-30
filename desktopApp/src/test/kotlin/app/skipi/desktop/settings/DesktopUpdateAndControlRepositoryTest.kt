// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.updater.AppUpdateChannel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopUpdateAndControlRepositoryTest {
    private val otherChannel = AppUpdateChannel.entries.first { it != AppUpdateChannel.Stable }

    private var settings = DesktopAppSettings(allowExternalControl = true, appUpdateChannelId = otherChannel.id)
    private var saves = 0

    private val repository = DesktopSettingsRepository(
        readSettings = { settings },
        saveSettings = { saves++; Result.success(Unit) },
        publishSettings = { settings = it },
        readServers = { DesktopServerLibrary() },
        saveServers = { Result.success(Unit) },
        publishServers = {},
        readConfigs = { DesktopConfigLibrary() },
        saveConfigs = { Result.success(Unit) },
        publishConfigs = {},
    )

    @Test
    fun theSharedSettingsCarryExternalControlAndTheChannel() {
        val state = repository.state.value

        assertEquals(true, state.application.externalControlEnabled)
        assertEquals(otherChannel, state.updates?.channel)
        // Desktop has no such choices, so it states none.
        assertNull(state.updates?.autoInstallAtNight)
        assertNull(state.updates?.viaProxy)
    }

    @Test
    fun sharedChangesAreSaved() = runTest {
        repository.update {
            it.copy(
                application = it.application.copy(externalControlEnabled = false),
                updates = it.updates?.copy(channel = AppUpdateChannel.Stable),
            )
        }

        assertEquals(false, settings.allowExternalControl)
        assertEquals(AppUpdateChannel.Stable.id, settings.appUpdateChannelId)
    }

    @Test
    fun aSharedRecordWithoutThemKeepsTheSavedValues() = runTest {
        repository.update { it.copy(application = it.application.copy(externalControlEnabled = null), updates = null) }

        assertEquals(true, settings.allowExternalControl)
        assertEquals(otherChannel.id, settings.appUpdateChannelId)
        assertEquals(0, saves)
    }
}

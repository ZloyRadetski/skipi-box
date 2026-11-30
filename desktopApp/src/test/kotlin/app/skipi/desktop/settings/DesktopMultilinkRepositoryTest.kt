// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.multilink.MultilinkSettings
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopMultilinkRepositoryTest {
    private val configured = MultilinkSettings(enabled = true, excluded = listOf("Ethernet 2"), weights = mapOf("Wi-Fi" to 2.0))

    private var settings = DesktopAppSettings(multilink = configured)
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
    fun theSharedSettingsCarryLinkMerging() {
        assertEquals(configured, repository.state.value.multilink)
    }

    @Test
    fun aSharedChangeOfLinkMergingIsSaved() = runTest {
        val changed = configured.copy(enabled = false, phoneCooling = true)

        repository.update { it.copy(multilink = changed) }

        assertEquals(changed, settings.multilink)
        assertEquals(changed, repository.state.value.multilink)
        assertEquals(1, saves)
    }

    @Test
    fun aSharedRecordWithoutTheSectionKeepsTheSavedValue() = runTest {
        repository.update { it.copy(multilink = null) }

        assertEquals(configured, settings.multilink)
        assertEquals(0, saves)
    }
}

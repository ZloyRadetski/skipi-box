// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import app.AppState
import app.skipi.app.model.PersistedSettings
import data.repository.applyPersistedSettings
import data.repository.toPersistedSettings
import features.multilink.MultilinkSettings
import kotlin.test.Test
import kotlin.test.assertEquals

/** Link merging travels through PersistedSettings like the other settings both clients have. */
class MultilinkPersistenceTest {
    private val configured = MultilinkSettings(
        enabled = true,
        excluded = listOf("Ethernet 2"),
        weights = mapOf("Wi-Fi" to 2.0),
        limits = mapOf("Cellular" to 15.5),
        phones = listOf("Cellular"),
        phoneCooling = true,
        coolMbps = 8.0,
    )

    @Test
    fun theSettingsCarryLinkMerging() {
        assertEquals(configured, AppState(multilink = configured).toPersistedSettings().multilink)
    }

    @Test
    fun applyingTheSettingsRestoresLinkMerging() {
        val restored = AppState().applyPersistedSettings(AppState(multilink = configured).toPersistedSettings())

        assertEquals(configured, restored.multilink)
    }

    @Test
    fun recordsWrittenBeforeTheSectionExistedKeepTheStateValue() {
        val restored = AppState(multilink = configured).applyPersistedSettings(PersistedSettings())

        assertEquals(configured, restored.multilink)
    }
}

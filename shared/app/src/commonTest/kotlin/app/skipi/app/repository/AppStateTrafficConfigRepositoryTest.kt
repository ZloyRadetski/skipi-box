// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.AppState
import app.skipi.app.store.InMemoryAppStateStore
import data.repository.toTrafficConfigRecord
import features.config.newAndroidTrafficConfig
import features.config.withSkipiSettingsInRawConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Android storage of traffic profiles: they live inside the application state. */
class AppStateTrafficConfigRepositoryTest {
    private val first = newAndroidTrafficConfig(1, "First", "[General]\n").withSkipiSettingsInRawConfig()
    private val second = newAndroidTrafficConfig(2, "Second", "[General]\n").withSkipiSettingsInRawConfig()
    private val initial = AppState(trafficConfigs = listOf(first, second), activeTrafficConfigId = 2, nextTrafficConfigId = 5)

    @Test
    fun editsAreWrittenIntoTheStateAndNothingElseChanges() = runTest {
        val store = InMemoryAppStateStore(initial)
        var reconciled = 0
        val repository = appStateTrafficConfigRepository(store, backgroundScope) { reconciled++ }

        repository.upsert(first.toTrafficConfigRecord().copy(locked = true))
        repository.remove(2)

        val state = store.currentState
        assertEquals(listOf(1), state.trafficConfigs.map { it.id })
        assertEquals(true, state.trafficConfigs.single().updateLocked)
        assertEquals(initial.copy(trafficConfigs = state.trafficConfigs, activeTrafficConfigId = 1), state)
        assertEquals(2, reconciled)
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import app.AppState
import org.junit.Assert.assertEquals
import org.junit.Test

class AppSettingsPreferencesUnchangedSaveTest {
    private val preferences = CountingSharedPreferences()
    private val settings = AppSettingsPreferences(FakePreferencesContext(preferences))

    @Test
    fun savingAnUnchangedStateWritesNothing() {
        val state = AppState()
        settings.save(state)
        preferences.resetWriteCounts()

        settings.save(state, previous = state)

        assertEquals(emptySet<String>(), preferences.writes.keys.toSet())
    }

    @Test
    fun changingOneBooleanWritesOnlyItsKey() {
        val first = AppState()
        settings.save(first)
        preferences.resetWriteCounts()
        val second = first.copy(enableHaptics = !first.enableHaptics)

        settings.save(second, previous = first)

        assertEquals(1, preferences.writes.size)
        assertEquals(second.enableHaptics, settings.load().enableHaptics)
    }
}

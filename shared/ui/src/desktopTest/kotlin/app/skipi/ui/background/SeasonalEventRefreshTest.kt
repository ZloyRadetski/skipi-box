// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.background

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import app.seasonal.SeasonalEvent
import kotlin.test.Test
import kotlin.test.assertEquals

/** A window left open over the first or last day of a season picks the change up without a restart. */
class SeasonalEventRefreshTest {
    private fun ImageComposeScene.settle() {
        repeat(10) { frame ->
            render(frame * 16_666_667L).close()
            Thread.sleep(20)
        }
    }

    @Test
    fun theEventFollowsTheCalendarWhileTheScreenStaysOpen() {
        var today = CalendarDay(month = 11, dayOfMonth = 30)
        var seen: SeasonalEvent? = null
        val scene = ImageComposeScene(width = 10, height = 10)
        try {
            scene.setContent { seen = rememberSeasonalEvent(enabled = true, recheckMillis = 10L) { today } }
            scene.settle()
            assertEquals(null, seen)

            today = CalendarDay(month = 12, dayOfMonth = 1)
            scene.settle()
            assertEquals(SeasonalEvent.NewYear, seen)

            today = CalendarDay(month = 1, dayOfMonth = 15)
            scene.settle()
            assertEquals(null, seen)
        } finally {
            scene.close()
        }
    }

    @Test
    fun theSettingTakesEffectAtOnce() {
        var enabled by mutableStateOf(true)
        var seen: SeasonalEvent? = null
        val scene = ImageComposeScene(width = 10, height = 10)
        try {
            scene.setContent {
                seen = rememberSeasonalEvent(enabled = enabled, recheckMillis = 3_600_000L) { CalendarDay(12, 25) }
            }
            scene.settle()
            assertEquals(SeasonalEvent.NewYear, seen)

            enabled = false
            scene.settle()
            assertEquals(null, seen)
        } finally {
            scene.close()
        }
    }
}

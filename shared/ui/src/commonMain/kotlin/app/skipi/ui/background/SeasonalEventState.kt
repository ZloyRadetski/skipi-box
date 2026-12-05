// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.background

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import app.seasonal.SeasonalEvent
import app.seasonal.activeSeasonalEvent
import kotlinx.coroutines.delay

/** A local calendar day as the host reads it: [month] is 1..12. */
data class CalendarDay(val month: Int, val dayOfMonth: Int)

/** How often an open screen asks for the date again. */
const val SeasonalRecheckMillis = 10L * 60L * 1000L

/** The active seasonal event; the date is read again every [recheckMillis], so a long-open window follows it. */
@Composable
fun rememberSeasonalEvent(
    enabled: Boolean,
    recheckMillis: Long = SeasonalRecheckMillis,
    today: () -> CalendarDay,
): SeasonalEvent? {
    val currentToday by rememberUpdatedState(today)
    var day by remember { mutableStateOf(today()) }
    LaunchedEffect(enabled, recheckMillis) {
        while (enabled) {
            day = currentToday()
            delay(recheckMillis)
        }
    }
    return activeSeasonalEvent(day.month, day.dayOfMonth, enabled)
}

/** The active seasonal event for the whole app, so decorations deep in a page can follow it without a parameter. */
val LocalSeasonalEvent = compositionLocalOf<SeasonalEvent?> { null }

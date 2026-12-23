// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.background

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import app.skipi.ui.anim.LocalReduceMotion
import app.seasonal.SeasonalEvent

/**
 * Decorates the whole window for [event]. Hosts use it once, around their navigation: a page draws its own background,
 * and a back swipe shows several pages at a time, so a decoration inside the pages would be seen several times.
 */
@Composable
fun SkipiSeasonalDecoration(event: SeasonalEvent?, reduceMotion: Boolean, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalSeasonalEvent provides event, LocalReduceMotion provides reduceMotion) { content() }
        if (event == SeasonalEvent.NewYear) NewYearOverlay(reduceMotion)
    }
}

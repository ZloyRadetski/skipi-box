// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.background

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.seasonal.SeasonalEvent
import app.skipi.ui.settings.AppearanceSettingValues
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The decoration belongs to the window: however many pages a back swipe shows, there is one garland and it stays put. */
class SeasonalDecorationTest {
    private fun picture(content: @Composable () -> Unit): ByteArray {
        val scene = ImageComposeScene(width = 400, height = 600, density = Density(1f)) { content() }
        try {
            scene.render(0L).close()
            return scene.render(1_000_000_000L).use { image -> image.peekPixels()!!.buffer.bytes }
        } finally {
            scene.close()
        }
    }

    @Composable
    private fun Page() = SkipiAppBackground(
        style = AppearanceSettingValues.BackgroundStyleClassic, isDark = true, solidColor = Color.Black,
        isConnected = false, dimPercent = 0, photo = null, reduceMotion = true,
    ) {}

    /** Three stacked pages, the upper two swiped aside by different distances. */
    @Composable
    private fun SwipedPages(event: SeasonalEvent?) = SkipiSeasonalDecoration(event, reduceMotion = true) {
        Page()
        Box(Modifier.offset(x = 90.dp)) { Page() }
        Box(Modifier.offset(x = 210.dp)) { Page() }
    }

    @Test
    fun swipingPagesLeavesOneGarlandInPlace() {
        val still = picture { SkipiSeasonalDecoration(SeasonalEvent.NewYear, reduceMotion = true) { Page() } }
        assertContentEquals(still, picture { SwipedPages(SeasonalEvent.NewYear) })
        assertFalse(still.contentEquals(picture { SwipedPages(null) }), "there is no decoration at all")
    }

    @Test
    fun pagesKnowTheSeason() {
        var seen: SeasonalEvent? = null
        picture { SkipiSeasonalDecoration(SeasonalEvent.NewYear, reduceMotion = true) { seen = LocalSeasonalEvent.current } }
        assertEquals(SeasonalEvent.NewYear, seen)
    }
}

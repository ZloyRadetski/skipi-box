// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.seasonal.SeasonalEvent
import app.skipi.ui.background.LocalSeasonalEvent
import app.skipi.ui.theme.ProvideSkipiTheme
import app.skipi.ui.theme.SkipiVisualProfile
import app.skipi.ui.theme.resolveBaseAppearanceColors
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** For the New Year the big power button wears a Santa hat. */
class SantaHatTest {
    private val colors = SkipiProxyHeroColors(
        surface = Color.Black, raisedSurface = Color.DarkGray, border = Color.Gray, accent = Color.Blue,
        text = Color.White, mutedText = Color.Gray, connectedStatus = Color.Green,
    )
    private val state = SkipiProxyHeroState(SkipiConnectionHeroPhase.Disconnected, title = "Off", subtitle = "Server")

    private fun scene(content: @Composable () -> Unit) =
        ImageComposeScene(width = 400, height = 480, density = Density(1f)).apply {
            setContent {
                ProvideSkipiTheme(
                    colors = resolveBaseAppearanceColors(isDark = true),
                    fontFamily = null,
                    fontSizeMode = null,
                    fontWeightMode = null,
                    visualProfile = SkipiVisualProfile.Desktop,
                    content = content,
                )
            }
        }

    @Composable
    private fun Hero(legacy: Boolean = false, onToggle: () -> Unit = {}) {
        if (legacy) {
            SkipiProxyHeroLegacyCard(state, colors, SkipiProxyHeroTypography(), onToggle = onToggle)
        } else {
            SkipiProxyHeroClassicCard(state, colors, SkipiProxyHeroTypography(), onToggle = onToggle)
        }
    }

    private fun picture(content: @Composable () -> Unit): Bitmap {
        val scene = scene(content)
        try {
            scene.render(0L).close()
            return scene.render(1_000_000_000L).use { image: Image -> Bitmap.makeFromImage(image) }
        } finally {
            scene.close()
        }
    }

    /** Pixels of the hat's red cloth; nothing else in these heroes is red. */
    private fun redPixels(content: @Composable () -> Unit): Int {
        val bitmap = picture(content)
        var count = 0
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val c = bitmap.getColor(x, y)
            if ((c shr 16 and 255) > 140 && (c shr 8 and 255) < 80 && (c and 255) < 90) count++
        }
        return count
    }

    @Test
    fun theClassicButtonWearsTheHatOnlyInTheSeason() {
        assertEquals(0, redPixels { CompositionLocalProvider(LocalSeasonalEvent provides null) { Hero() } })
        val worn = redPixels { CompositionLocalProvider(LocalSeasonalEvent provides SeasonalEvent.NewYear) { Hero() } }
        assertTrue(worn > 1_500, "only $worn px of hat")
    }

    @Test
    fun theLegacyButtonWearsTheHatOnlyInTheSeason() {
        assertEquals(0, redPixels { CompositionLocalProvider(LocalSeasonalEvent provides null) { Hero(legacy = true) } })
        val worn = redPixels {
            CompositionLocalProvider(LocalSeasonalEvent provides SeasonalEvent.NewYear) { Hero(legacy = true) }
        }
        assertTrue(worn > 100, "only $worn px of hat")
    }

    @Test
    fun bothEndsOfTheBrimRestOnTheEdgeOfTheButtonAndTheHatLeansToTheLeft() {
        val bitmap = picture { CompositionLocalProvider(LocalSeasonalEvent provides SeasonalEvent.NewYear) { Hero() } }
        // The ring is 280 px wide and the button 1.1 times smaller; the hat's room is above them.
        val radius = 140f / SkipiClassicButtonRingRatio
        val centreY = 140f + radius * 0.34f
        // Degrees from the top of the button, clockwise, where its edge is under the white fur.
        val fur = (-90..90).filter { degrees ->
            val angle = degrees * PI / 180
            bitmap.getColor((200 + radius * sin(angle)).roundToInt(), (centreY - radius * cos(angle)).roundToInt()) == -1
        }
        val left = fur.filter { it < 0 }
        val right = fur.filter { it > 0 }
        assertTrue(left.size >= 8 && right.size >= 8, "the fur covers the edge at $fur")
        assertEquals(left.size.toFloat(), right.size.toFloat(), 4f, "one end is further out than the other: $fur")
        val lean = -(left.average() + right.average()) / 2
        assertTrue(lean in 10.0..18.0, "the hat leans by $lean degrees")
    }

    @Test
    fun theHeroLeavesRoomForTheHatSoAScrollingParentDoesNotCutIt() {
        val bitmap = picture {
            CompositionLocalProvider(LocalSeasonalEvent provides SeasonalEvent.NewYear) {
                Box(Modifier.padding(top = 60.dp)) { Hero() }
            }
        }
        for (y in 0 until 60) for (x in 0 until bitmap.width) {
            assertEquals(0, bitmap.getColor(x, y), "the hat sticks out of the hero at $x, $y")
        }
    }

    @Test
    fun theHatLetsTouchesThroughToTheButton() {
        var toggles = 0
        val scene = scene {
            CompositionLocalProvider(LocalSeasonalEvent provides SeasonalEvent.NewYear) { Hero(onToggle = { toggles++ }) }
        }
        try {
            scene.render(0L).close()
            // On the upper part of the button, which the hat covers.
            val point = Offset(200f, 90f)
            scene.sendPointerEvent(PointerEventType.Press, point)
            scene.render(50_000_000L).close()
            scene.sendPointerEvent(PointerEventType.Release, point)
            scene.render(100_000_000L).close()
            assertEquals(1, toggles)
        } finally {
            scene.close()
        }
    }
}

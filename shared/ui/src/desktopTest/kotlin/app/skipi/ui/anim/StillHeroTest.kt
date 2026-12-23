// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.anim

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import app.skipi.ui.background.SkipiAppBackground
import app.skipi.ui.background.SkipiSeasonalDecoration
import app.skipi.ui.home.SkipiProxyHeroAnimatedHourglassIcon
import app.skipi.ui.home.SkipiProxyHeroConnectingSpinner
import app.skipi.ui.home.SkipiProxyHeroPowerButtonWaves
import app.skipi.ui.home.rememberSkipiProxyHeroPulse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.jetbrains.skia.Bitmap

/**
 * Power saving stills the hero too, and the progress indicators ask for no frames while nobody can see them.
 */
class StillHeroTest {
    /** Renders a few frames and reports whether the content still asks for more, with the last picture. */
    private fun <T> frames(content: @Composable () -> Unit, result: (ImageComposeScene, Bitmap) -> T): T {
        val scene = ImageComposeScene(width = 120, height = 120, density = Density(1f)).apply { setContent(content = content) }
        try {
            for (frame in 0..5) {
                scene.render(frame * 100_000_000L).close()
                Thread.sleep(60)
            }
            return scene.render(600_000_000L).use {
                // A stepped clock asks for its next frame only after its sleep.
                Thread.sleep(80)
                result(scene, Bitmap.makeFromImage(it))
            }
        } finally {
            scene.close()
        }
    }

    private fun moves(content: @Composable () -> Unit) = frames(content) { scene, _ -> scene.hasInvalidations() }

    @Test
    fun reducedMotionLeavesAStaticRingAroundTheConnectedButton() {
        var alpha = 0
        val moving = frames({
            CompositionLocalProvider(LocalReduceMotion provides true) { SkipiProxyHeroPowerButtonWaves(accent = Color.Green) }
        }) { scene, picture ->
            // Just outside the 86 dp button the hero draws over the waves.
            alpha = picture.getColor(60, 60 - 46) ushr 24
            scene.hasInvalidations()
        }

        assertFalse(moving)
        assertTrue(alpha > 20, "no ring shows outside the button: alpha $alpha")
    }

    @Test
    fun reducedMotionRestsThePulse() {
        var value = 0f
        val moving = moves {
            CompositionLocalProvider(LocalReduceMotion provides true) {
                value = rememberSkipiProxyHeroPulse(enabled = true, initialValue = 1f, targetValue = 2f, durationMillis = 800).value
            }
        }

        assertFalse(moving)
        assertEquals(1f, value)
    }

    @Test
    fun theWindowDecorationsPassReducedMotionOnToThePages() {
        var background = false
        var seasonal = false
        moves {
            SkipiAppBackground(
                style = 0, isDark = true, solidColor = Color.Black, isConnected = false, dimPercent = 0, photo = null,
                reduceMotion = true,
            ) { background = LocalReduceMotion.current }
        }
        moves { SkipiSeasonalDecoration(event = null, reduceMotion = true) { seasonal = LocalReduceMotion.current } }

        assertTrue(background, "the background does not say so")
        assertTrue(seasonal, "the seasonal decoration does not say so")
    }

    @Test
    fun theSpinnerAndHourglassTurnWhileVisibleEvenWithReducedMotion() {
        assertTrue(moves { CompositionLocalProvider(LocalReduceMotion provides true) { SkipiProxyHeroConnectingSpinner(Color.Green) } })
        assertTrue(moves { CompositionLocalProvider(LocalReduceMotion provides true) { SkipiProxyHeroAnimatedHourglassIcon(color = Color.Green) } })
    }

    @Test
    fun theSpinnerRestsOutOfSight() {
        assertFalse(moves { CompositionLocalProvider(LocalDecorativeMotion provides false) { SkipiProxyHeroConnectingSpinner(Color.Green) } })
    }

    @Test
    fun theHourglassRestsOutOfSight() {
        assertFalse(moves { CompositionLocalProvider(LocalDecorativeMotion provides false) { SkipiProxyHeroAnimatedHourglassIcon(color = Color.Green) } })
    }
}

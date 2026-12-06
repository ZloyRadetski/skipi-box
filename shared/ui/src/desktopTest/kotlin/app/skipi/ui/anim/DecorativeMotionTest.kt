// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.anim

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import app.skipi.ui.home.SkipiProxyHeroPowerButtonWaves
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Compose on the desktop draws the whole window again for every frame anything asks for, so a decoration ticking at
 * 25 frames a second kept the window busy even while the person worked in another one. The host says when the window
 * is out of sight or out of use ([LocalDecorativeMotion]), and decorations then ask for no frames at all.
 */
class DecorativeMotionTest {
    private val step = 100_000_000L

    /** Renders frames [frames], [step] apart, with some real time between them for the clock's delay. */
    private fun ImageComposeScene.frames(frames: IntRange) {
        for (frame in frames) {
            render(frame * step).close()
            Thread.sleep(60)
        }
    }

    private fun clockScene(motion: MutableState<Boolean>, seen: (Long) -> Unit) =
        ImageComposeScene(width = 40, height = 40, density = Density(1f)).apply {
            setContent {
                CompositionLocalProvider(LocalDecorativeMotion provides motion.value) {
                    val clock = rememberDecorativeClock(enabled = true)
                    seen(clock.value)
                }
            }
        }

    @Test
    fun aClockOfAWindowOutOfUseAsksForNoFrames() {
        val scene = clockScene(mutableStateOf(false)) {}
        try {
            scene.frames(0..4)
            assertFalse(scene.hasInvalidations())
        } finally {
            scene.close()
        }
    }

    @Test
    fun aPausedClockHoldsItsTimeAndGoesOnFromItWhenTheWindowComesBack() {
        val motion = mutableStateOf(true)
        var last = 0L
        val scene = clockScene(motion) { last = it }
        try {
            scene.frames(0..5)
            assertTrue(last > 0L, "the clock did not run")

            // The frame that brings the pause still runs the clock's waiting tick before the recomposition stops it.
            motion.value = false
            scene.frames(6..6)
            val beforePause = last
            scene.frames(7..20)
            assertEquals(beforePause, last, "the clock moved while paused")

            motion.value = true
            scene.frames(21..24)
            assertTrue(last > beforePause, "the clock did not go on")
            // Going on from where it stopped: the 1.5 s the window was away are not skipped over.
            assertTrue(last - beforePause < 1_000L, "the clock jumped by ${last - beforePause} ms")
        } finally {
            scene.close()
        }
    }

    @Test
    fun theConnectionWavesRestWhileTheWindowIsOutOfUse() {
        val scene = ImageComposeScene(width = 120, height = 120, density = Density(1f)).apply {
            setContent {
                CompositionLocalProvider(LocalDecorativeMotion provides false) {
                    SkipiProxyHeroPowerButtonWaves(accent = Color.Green)
                }
            }
        }
        try {
            scene.frames(0..4)
            assertFalse(scene.hasInvalidations())
        } finally {
            scene.close()
        }
    }

    @Test
    fun theConnectionWavesMoveWhileTheWindowIsInUse() {
        val scene = ImageComposeScene(width = 120, height = 120, density = Density(1f)).apply {
            setContent { SkipiProxyHeroPowerButtonWaves(accent = Color.Green) }
        }
        try {
            scene.frames(0..4)
            assertTrue(scene.hasInvalidations())
        } finally {
            scene.close()
        }
    }
}

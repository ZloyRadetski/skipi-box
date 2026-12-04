// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.background

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse

/** The New Year decoration is decorative animation: it follows the frame clock and rests when asked to. */
class NewYearOverlayClockTest {
    /** Renders [frames] frames, [stepNanos] apart on the frame clock and some real time apart, and returns the last one. */
    private fun ImageComposeScene.frames(frames: IntRange, stepNanos: Long): ByteArray {
        var last = ByteArray(0)
        for (frame in frames) {
            val image = render(frame * stepNanos)
            last = image.peekPixels()!!.buffer.bytes
            image.close()
            Thread.sleep(60)
        }
        return last
    }

    private fun scene(reduceMotion: Boolean) = ImageComposeScene(width = 480, height = 640, density = Density(1f)).apply {
        setContent { NewYearOverlay(reduceMotion) }
    }

    @Test
    fun aPausedFrameClockHoldsThePictureStill() {
        val scene = scene(reduceMotion = false)
        try {
            val first = scene.frames(0..4, stepNanos = 0L)
            val later = scene.frames(5..12, stepNanos = 0L)
            assertContentEquals(first, later)
        } finally {
            scene.close()
        }
    }

    @Test
    fun theSnowMovesWithTheFrameClock() {
        val scene = scene(reduceMotion = false)
        try {
            val first = scene.frames(0..2, stepNanos = 500_000_000L)
            val later = scene.frames(3..8, stepNanos = 500_000_000L)
            assertFalse(first.contentEquals(later), "the decoration did not move")
        } finally {
            scene.close()
        }
    }

    @Test
    fun reducedMotionRequestsNoFrames() {
        val scene = scene(reduceMotion = true)
        try {
            scene.frames(0..4, stepNanos = 16_666_667L)
            assertFalse(scene.hasInvalidations())
        } finally {
            scene.close()
        }
    }
}

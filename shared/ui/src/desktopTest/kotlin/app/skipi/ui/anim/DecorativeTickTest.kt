// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.anim

import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Decorations that start at different moments must wake on the same display frames, or their redraw rates add up,
 * and putting them on one grid must not make any of them redraw more often than it did alone.
 */
class DecorativeTickTest {
    private val rates = listOf(60, 90, 120, 144)

    /** The display frames on which a loop started at frame [first] draws: after each sleep it waits for the next one. */
    private fun ticks(hz: Int, first: Int, delayFor: (Long) -> Long): List<Int> {
        val vsync = 1000.0 / hz
        val result = mutableListOf(first)
        while (result.last() < hz * 10) {
            val frame = result.last() * vsync
            val wake = frame + delayFor(ceil(frame - 1e-9).toLong())
            result += maxOf(result.last() + 1, ceil(wake / vsync - 1e-9).toInt())
        }
        return result
    }

    private fun aligned(hz: Int, first: Int) =
        ticks(hz, first) { nextTickDelayMillis(it, SharedDecorativeFrameMillis) }

    @Test
    fun theSleepEndsOnTheNextPointOfTheSharedGrid() {
        assertEquals(40L, nextTickDelayMillis(0L, 40L))
        assertEquals(39L, nextTickDelayMillis(1L, 40L))
        assertEquals(1L, nextTickDelayMillis(79L, 40L))
        assertEquals(40L, nextTickDelayMillis(80L, 40L))
    }

    @Test
    fun loopsStartedAtDifferentMomentsShareTheirFrames() {
        for (hz in rates) {
            val one = aligned(hz, first = 0).filter { it > hz }
            val other = aligned(hz, first = 1).filter { it > hz }

            assertEquals(one.dropLast(2), other.dropLast(2).takeLast(one.size - 2), "$hz Hz")
        }
    }

    @Test
    fun noLoopRedrawsMoreOftenThanItDidAloneOrMissesAGridPoint() {
        for (hz in rates) {
            for (first in 0..7) {
                val before = ticks(hz, first) { DecorativeFrameMillis }
                val after = aligned(hz, first)
                // Joining the grid may cost one short step at the start.
                assertTrue(after.size <= before.size + 1, "$hz Hz: ${after.size} frames instead of ${before.size}")

                val longest = after.zipWithNext { a, b -> (b - a) * 1000.0 / hz }.drop(1).max()
                assertTrue(longest < SharedDecorativeFrameMillis + 1000.0 / hz + 1, "$hz Hz: a gap of $longest ms")
            }
        }
    }
}

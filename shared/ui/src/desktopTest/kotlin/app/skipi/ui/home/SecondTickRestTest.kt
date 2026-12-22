// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.skipi.ui.settings.rememberMultilinkCoreStatus
import features.multilink.MultilinkSync
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark

/**
 * A screen that is off or covered draws no frames, but its effects stay alive: a loop that only waits a second woke
 * the phone every second for as long as the tunnel's process lived. Such a loop must also wait for a frame.
 */
class SecondTickRestTest {
    private class CountingMark(val reads: AtomicInteger) : TimeMark {
        override fun elapsedNow(): Duration = reads.incrementAndGet().seconds
    }

    /** How many reads come in 3.2 s without a frame, and then in 2.4 s with frames. */
    private fun reads(counter: AtomicInteger, content: @Composable () -> Unit): Pair<Int, Int> {
        val scene = ImageComposeScene(width = 40, height = 40, density = Density(1f)).apply { setContent(content) }
        try {
            var frame = 0L
            fun draw(times: Int) = repeat(times) {
                scene.render(frame++ * 100_000_000L).close()
                Thread.sleep(100)
            }
            draw(3)
            val before = counter.get()
            Thread.sleep(3_200)
            val covered = counter.get() - before
            val back = counter.get()
            draw(24)
            return covered to counter.get() - back
        } finally {
            scene.close()
        }
    }

    @Test
    fun theSessionTimerRestsWhileNothingIsDrawn() {
        val counter = AtomicInteger()
        val mark = CountingMark(counter)
        val (covered, shown) = reads(counter) { rememberSessionDuration(connected = true, connectedSince = mark) }
        assertTrue(covered <= 1, "the timer ticked $covered times without a frame")
        assertTrue(shown >= 2, "the timer ticked only $shown times on the screen")
    }

    @Test
    fun theLinkMergingStatusRestsWhileNothingIsDrawn() {
        val counter = AtomicInteger()
        val sync = MultilinkSync(apply = { Result.success(Unit) }, readStatus = { counter.incrementAndGet(); Result.success("{}") })
        val (covered, shown) = reads(counter) { rememberMultilinkCoreStatus(sync, enabled = true, tunnelRunning = true) }
        assertTrue(covered <= 1, "Core was asked $covered times without a frame")
        assertTrue(shown >= 2, "Core was asked only $shown times on the screen")
    }
}

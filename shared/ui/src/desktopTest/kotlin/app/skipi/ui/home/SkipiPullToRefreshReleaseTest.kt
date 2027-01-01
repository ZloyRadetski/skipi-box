// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import app.skipi.ui.components.PullRefreshPhase
import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals

class SkipiPullToRefreshReleaseTest {
    private class StepClock : MonotonicFrameClock {
        private var nanos = 0L
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            nanos += 16_000_000L
            return onFrame(nanos)
        }
    }

    @Test
    fun aPointerReleaseWhileRefreshingKeepsTheIndicatorAtTheThreshold() = runBlocking(StepClock()) {
        val state = SkipiPullToRefreshController(CoroutineScope(coroutineContext)).apply {
            thresholdPx = 72f
            maxDragDistancePx = 360f
        }
        var refreshes = 0
        state.updateCallbacks(onRefresh = { refreshes++ })
        state.showRefreshing()
        assertEquals(PullRefreshPhase.Refreshing, state.refreshState)
        assertEquals(72f, state.dragOffset)

        state.onPointerReleased()
        yield()

        assertEquals(PullRefreshPhase.Refreshing, state.refreshState)
        assertEquals(72f, state.dragOffset)
        assertEquals(0, refreshes)
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AppPullToRefreshUiTest {
    @Test
    fun aQuickRefreshReturnsTheListOnceWithoutJumping() = refreshMovesTheListBackOnce(workMillis = 0)

    @Test
    fun aRefreshThatEndsWhileTheHeaderSettlesReturnsTheListOnce() = refreshMovesTheListBackOnce(workMillis = 100)

    @Test
    fun aLongRefreshReturnsTheListOnceWithoutJumping() = refreshMovesTheListBackOnce(workMillis = 1_500)

    private fun refreshMovesTheListBackOnce(workMillis: Long) = runComposeUiTest {
        var refreshes = 0
        mainClock.autoAdvance = false
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                var refreshing by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                AppPullToRefresh(
                    isRefreshing = refreshing,
                    onRefresh = {
                        scope.launch {
                            refreshes++
                            refreshing = true
                            delay(workMillis)
                            refreshing = false
                        }
                    },
                    modifier = Modifier.fillMaxSize().testTag("pull"),
                ) {
                    LazyColumn(Modifier.fillMaxSize().testTag("list")) {
                        items(100) { Text("line $it", Modifier.height(20.dp)) }
                    }
                }
            }
        }
        mainClock.advanceTimeByFrame()
        fun top() = onNodeWithTag("list").fetchSemanticsNode().positionInRoot.y
        val rest = top()

        onNodeWithTag("pull").performTouchInput {
            down(Offset(centerX, 20f))
            repeat(20) { moveBy(Offset(0f, 15f)) }
        }
        mainClock.advanceTimeByFrame()
        assertTrue(top() > rest, "the pull must open the header")
        onNodeWithTag("pull").performTouchInput { up() }

        val positions = buildList {
            repeat(240) {
                mainClock.advanceTimeByFrame()
                add(top())
            }
        }
        val rises = positions.zipWithNext().filter { (before, after) -> after - before > 0.5f }
        assertEquals(1, refreshes)
        assertTrue(rises.isEmpty(), "the list jumped back down ${rises.size} times: $rises")
        assertTrue(abs(positions.last() - rest) < 0.5f, "the list must end where it was, not at ${positions.last()}")
    }
}

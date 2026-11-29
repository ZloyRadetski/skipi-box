// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import sh.calvin.reorderable.ReorderableItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * A server row takes its drag handle as a Modifier. A tick of the traffic statistics or a batch of pings recomposes the
 * list; the rows can only skip that work when the reorder state and the handle stay equal.
 */
@OptIn(ExperimentalTestApi::class)
class ReorderDragHandleStabilityTest {
    @Test
    fun theGridReorderStateSurvivesRecomposition() = runComposeUiTest {
        var tick by mutableIntStateOf(0)
        val states = mutableListOf<SkipiReorderableLazyGridState>()
        setContent {
            // Read here so the next tick recomposes this scope.
            val current = tick
            val state = rememberReorderableGridStateByKey(
                lazyGridState = rememberLazyGridState(),
                hapticFeedback = LocalHapticFeedback.current,
            ) { _, _ -> }
            SideEffect {
                check(current >= 0)
                states += state
            }
        }
        waitForIdle()

        tick = 1
        waitForIdle()

        assertTrue(states.size >= 2, "the host must have recomposed")
        assertSame(states.first(), states.last())
    }

    @Test
    fun aRowThatTakesTheDragHandleIsSkippedWhenItsItemRecomposes() = runComposeUiTest {
        var tick by mutableIntStateOf(0)
        val itemRuns = IntArray(1)
        val rowRuns = IntArray(1)
        setContent {
            val gridState = rememberLazyGridState()
            val current = tick
            val reorderableState = rememberReorderableGridStateByKey(
                lazyGridState = gridState,
                hapticFeedback = LocalHapticFeedback.current,
            ) { _, _ -> }
            SideEffect { check(current >= 0) }
            LazyVerticalGrid(columns = GridCells.Fixed(1), state = gridState, modifier = Modifier.size(200.dp)) {
                items(listOf("server-1"), key = { it }) { key ->
                    ReorderableItem(state = reorderableState.reorderableState, key = key) { _ ->
                        val seen = tick
                        val dragModifier = Modifier.longPressReorderDragHandle(
                            scope = this,
                            enabled = true,
                            state = reorderableState,
                        )
                        SideEffect {
                            check(seen >= 0)
                            itemRuns[0]++
                        }
                        DragHandleRow(dragModifier, rowRuns)
                    }
                }
            }
        }
        waitForIdle()
        val itemRunsBefore = itemRuns[0]
        val rowRunsBefore = rowRuns[0]

        tick = 1
        waitForIdle()

        assertTrue(itemRuns[0] > itemRunsBefore, "the item must have recomposed")
        assertEquals(rowRunsBefore, rowRuns[0], "the row recomposed although its drag handle did not change")
    }
}

@Composable
private fun DragHandleRow(dragModifier: Modifier, runs: IntArray) {
    SideEffect { runs[0]++ }
    Box(dragModifier.size(40.dp))
}

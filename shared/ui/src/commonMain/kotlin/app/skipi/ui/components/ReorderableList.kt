// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableLazyGridState
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyGridState

@Stable
class SkipiReorderableLazyListState(
    val reorderableState: ReorderableLazyListState,
    val hapticFeedback: HapticFeedback,
)

@Stable
class SkipiReorderableLazyGridState(
    val reorderableState: ReorderableLazyGridState,
    val hapticFeedback: HapticFeedback,
)

@Composable
fun rememberReorderableGridStateByKey(
    lazyGridState: LazyGridState,
    hapticFeedback: HapticFeedback,
    scrollThresholdPadding: PaddingValues = PaddingValues(0.dp),
    onMove: (fromKey: Any, toKey: Any) -> Unit,
): SkipiReorderableLazyGridState {
    val currentOnMove = androidx.compose.runtime.rememberUpdatedState(onMove)
    val reorderableState = rememberReorderableLazyGridState(
        lazyGridState = lazyGridState,
        scrollThresholdPadding = scrollThresholdPadding,
    ) { from, to ->
        if (from.key == to.key) return@rememberReorderableLazyGridState
        currentOnMove.value(from.key, to.key)
        hapticFeedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }

    return remember(reorderableState, hapticFeedback) {
        SkipiReorderableLazyGridState(
            reorderableState = reorderableState,
            hapticFeedback = hapticFeedback,
        )
    }
}

@Composable
fun rememberReorderableScrollThresholdPadding(
    top: Dp = 0.dp,
    bottom: Dp = 0.dp,
): PaddingValues {
    return remember(top, bottom) {
        PaddingValues(top = top, bottom = bottom)
    }
}

private const val DragHandleModifierName = "app.skipi.ui.components.longPressReorderDragHandle"

/**
 * Equal for equal arguments, so a row that takes the handle as a parameter can skip recomposition. The library's own
 * handle is a new `composed` modifier on every call.
 */
fun Modifier.longPressReorderDragHandle(
    scope: ReorderableCollectionItemScope,
    enabled: Boolean,
    state: SkipiReorderableLazyListState,
    onDragStarted: (() -> Unit)? = null,
    onDragStopped: (() -> Unit)? = null,
): Modifier = composed(
    DragHandleModifierName,
    scope,
    enabled,
    state,
    onDragStarted,
    onDragStopped,
) {
    with(scope) {
        Modifier.longPressDraggableHandle(
            enabled = enabled,
            onDragStarted = {
                state.hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                onDragStarted?.invoke()
            },
            onDragStopped = {
                state.hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
                onDragStopped?.invoke()
            },
        )
    }
}

fun Modifier.longPressReorderDragHandle(
    scope: ReorderableCollectionItemScope,
    enabled: Boolean,
    state: SkipiReorderableLazyGridState,
    onDragStarted: (() -> Unit)? = null,
    onDragStopped: (() -> Unit)? = null,
): Modifier = composed(
    DragHandleModifierName,
    scope,
    enabled,
    state,
    onDragStarted,
    onDragStopped,
) {
    with(scope) {
        Modifier.longPressDraggableHandle(
            enabled = enabled,
            onDragStarted = {
                state.hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                onDragStarted?.invoke()
            },
            onDragStopped = {
                state.hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
                onDragStopped?.invoke()
            },
        )
    }
}

fun <T> List<T>.moveItem(
    fromIndex: Int,
    toIndex: Int,
): List<T> {
    if (fromIndex !in indices || toIndex !in indices || fromIndex == toIndex) {
        return this
    }

    return toMutableList().apply {
        add(toIndex, removeAt(fromIndex))
    }
}






// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.navigation

import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import app.skipi.ui.anim.LocalDecorativeMotion
import kotlin.math.abs

/**
 * Common top-level pager shell.
 *
 * Hosts own screen-specific state and services; this component owns only the
 * shared conversion from pager position to SKIPI's top-level destination.
 *
 * All top-level pages stay composed. With only the visible page kept, a switch composed the next page (Home is the
 * heavy one) for the first time inside the page animation and dropped frames; now a switch only slides pages that
 * are already there. The first frame composes the current page alone, so it is not held back by the others, and
 * they follow right after it.
 *
 * A kept page is told whether it is on screen: its [LocalDecorativeMotion] is false while it is slid out of sight,
 * or Home's decorations would keep ticking behind Settings.
 */
@Composable
fun SkipiMainPager(
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = false,
    content: @Composable (SkipiMainDestination) -> Unit,
) {
    var keepAllPages by remember { mutableStateOf(false) }
    HorizontalPager(
        state = pagerState,
        // Set by the first drawing, so the other pages are composed for the frame after it.
        modifier = modifier.drawWithContent {
            drawContent()
            if (!keepAllPages) keepAllPages = true
        },
        userScrollEnabled = userScrollEnabled,
        beyondViewportPageCount = if (keepAllPages) SkipiMainDestination.entries.size - 1 else 0,
        verticalAlignment = Alignment.Top,
    ) { pageIndex ->
        // Derived, so a page recomposes when it comes into or leaves sight and not on every scroll frame.
        val onScreen by remember(pagerState, pageIndex) {
            derivedStateOf { abs(pageIndex - pagerState.currentPage - pagerState.currentPageOffsetFraction) < 1f }
        }
        CompositionLocalProvider(LocalDecorativeMotion provides (LocalDecorativeMotion.current && onScreen)) {
            content(SkipiMainDestination.fromPageIndex(pageIndex))
        }
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.ui.home.SkipiPullToRefreshController
import app.skipi.ui.home.rememberSkipiPullToRefreshController
import app.skipi.ui.home.skipiPullToRefresh
import app.skipi.ui.text.themedFontWeight
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.LocalOverScrollState
import top.yukonga.miuix.kmp.utils.OverScrollState

/**
 * Pull to refresh over a list under a collapsing top bar. The gesture itself is Home's
 * ([SkipiPullToRefreshController]): a second copy of it here let two animations end one refresh, and the list
 * jumped up and down.
 */
@Composable
fun AppPullToRefresh(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    topAppBarScrollBehavior: ScrollBehavior? = null,
    color: Color = MiuixTheme.colorScheme.onSurfaceVariantActions,
    circleSize: Dp = 22.dp,
    refreshTexts: List<String> = emptyList(),
    refreshTextStyle: TextStyle = TextStyle(
        fontSize = 13.sp,
        fontWeight = themedFontWeight(FontWeight.Medium),
        color = color,
    ),
    content: @Composable () -> Unit,
) {
    val controller = rememberSkipiPullToRefreshController(isRefreshing, onRefresh)
    val overScrollState = LocalOverScrollState.current
    val connection = remember(controller, topAppBarScrollBehavior, overScrollState) {
        pullUnderTopBarConnection(controller, topAppBarScrollBehavior, overScrollState)
    }
    Box(modifier = modifier.skipiPullToRefresh(controller, connection)) {
        Column {
            AppRefreshHeader(
                controller = controller,
                circleSize = circleSize,
                color = color,
                refreshTexts = refreshTexts,
                refreshTextStyle = refreshTextStyle,
                modifier = Modifier.offset(y = contentPadding.calculateTopPadding()),
            )
            content()
        }
    }
}

/** The pull shares the scroll with the top bar: at rest the bar moves first, during a pull the pull does. */
private fun pullUnderTopBarConnection(
    controller: SkipiPullToRefreshController,
    topAppBarScrollBehavior: ScrollBehavior?,
    overScrollState: OverScrollState,
): NestedScrollConnection = object : NestedScrollConnection {
    private val topBar = topAppBarScrollBehavior?.nestedScrollConnection
    private val busy: Boolean
        get() = controller.phase == PullRefreshPhase.Refreshing || controller.phase == PullRefreshPhase.RefreshComplete

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = when {
        busy -> available
        controller.phase == PullRefreshPhase.Idle -> {
            val byTopBar = topBar?.onPreScroll(available, source) ?: Offset.Zero
            val byPull = if (overScrollState.isOverScrollActive) {
                Offset.Zero
            } else {
                controller.onPreScroll(available - byTopBar, source)
            }
            byTopBar + byPull
        }
        else -> {
            val byPull = controller.onPreScroll(available, source)
            byPull + (topBar?.onPreScroll(available - byPull, source) ?: Offset.Zero)
        }
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (busy) return available
        val byTopBar = topBar?.onPostScroll(consumed, available, source) ?: Offset.Zero
        return byTopBar + controller.onPostScroll(available - byTopBar, source)
    }

    override suspend fun onPreFling(available: Velocity): Velocity =
        controller.nestedScrollConnection.onPreFling(available)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        controller.nestedScrollConnection.onPostFling(consumed, available)
}

/** The header over a list: the shared pull-to-refresh header with the label of the current phase. */
@Composable
private fun AppRefreshHeader(
    controller: SkipiPullToRefreshController,
    circleSize: Dp,
    color: Color,
    refreshTexts: List<String>,
    refreshTextStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    val label = when (controller.phase) {
        PullRefreshPhase.Pulling -> refreshTexts.getOrNull(0).orEmpty()
        PullRefreshPhase.ThresholdReached -> refreshTexts.getOrNull(1).orEmpty()
        PullRefreshPhase.Refreshing -> refreshTexts.getOrNull(2).orEmpty()
        PullRefreshPhase.RefreshComplete -> refreshTexts.getOrNull(3).orEmpty()
        PullRefreshPhase.Idle -> ""
    }
    PullRefreshHeader(
        state = controller,
        circleSize = circleSize,
        color = color,
        label = label,
        labelStyle = refreshTextStyle,
        modifier = modifier,
    )
}

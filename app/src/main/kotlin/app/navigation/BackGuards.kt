// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState

/**
 * The "back" of the pages that must not simply be closed. While a page is still sliding back into view, the navigation
 * library turns its handlers off and takes a quick second gesture itself; it then asks here instead of closing the page.
 */
class BackGuards {
    private val handlers = mutableListOf<Pair<Any, () -> Unit>>()

    /** Returns the removal of this registration. */
    fun add(page: Any, onBack: () -> Unit): () -> Unit {
        val entry = page to onBack
        handlers += entry
        return { handlers.removeAll { it === entry } }
    }

    fun back(topPage: Any?, pop: () -> Unit) {
        val own = handlers.lastOrNull { it.first == topPage }?.second
        if (own != null) own() else pop()
    }
}

val LocalBackGuards = staticCompositionLocalOf<BackGuards?> { null }

/** The back stack key of the page being composed. */
val LocalPageKey = staticCompositionLocalOf<Any?> { null }

/** A page's own "back", in place of closing it. */
@Composable
fun PageBackHandler(onBack: () -> Unit) {
    val guards = LocalBackGuards.current
    val page = LocalPageKey.current
    val latest by rememberUpdatedState(onBack)
    DisposableEffect(guards, page) {
        val remove = if (guards != null && page != null) guards.add(page) { latest() } else null
        onDispose { remove?.invoke() }
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        onBackCompleted = onBack,
    )
}

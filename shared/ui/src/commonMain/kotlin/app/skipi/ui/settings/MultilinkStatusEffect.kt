// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import features.logs.AppLog
import features.multilink.MultilinkController
import features.multilink.MultilinkSettings
import features.multilink.MultilinkStatus
import features.multilink.MultilinkStatusEveryMillis
import features.multilink.MultilinkSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Applies [settings] to Core while [tunnelRunning] and returns Core's view of the links, refreshed every second while
 * merging is on. A refused setting goes to [onError]. Desktop hosts the link merging page with this; Android's
 * tunnel service applies the settings itself and the page only reads (see [rememberMultilinkCoreStatus]).
 *
 * The settings are applied whether or not the host is [visible]; the status reads follow it, and a new [refresh] value
 * asks for one more.
 */
@Composable
fun rememberMultilinkStatus(
    multilink: MultilinkSync,
    settings: MultilinkSettings,
    tunnelRunning: Boolean,
    visible: Boolean = true,
    refresh: Int = 0,
    onError: (Throwable) -> Unit,
): State<MultilinkStatus> {
    val controller = remember(multilink) {
        MultilinkController(
            scope = CoroutineScope(EmptyCoroutineContext),
            sync = multilink,
            settings = emptyFlow(),
            tunnelRunning = emptyFlow(),
            ioDispatcher = Dispatchers.IO,
        )
    }
    var applied by remember(multilink) { mutableStateOf(0) }
    LaunchedEffect(controller, settings, tunnelRunning) {
        // The controller owns the grace period and the apply; this effect only hands it the current state.
        controller.applyOnce(settings, tunnelRunning)
            ?.also { applied++ }
            ?.onFailure { error ->
                AppLog.warn("Multilink", "Link merging settings were not applied: ${error.message}")
                if (error !is UnsupportedOperationException) onError(error)
            }
    }
    // Both only grow, so their sum changes with either.
    return rememberMultilinkCoreStatus(multilink, settings.enabled, tunnelRunning, visible, refresh + applied)
}

/**
 * Core's view of the links, refreshed every second while merging is on and a tunnel runs. Out of [visible] it is read
 * once, and again for each new [refresh] value, and the last answer is kept.
 */
@Composable
fun rememberMultilinkCoreStatus(
    multilink: MultilinkSync,
    enabled: Boolean,
    tunnelRunning: Boolean,
    visible: Boolean = true,
    refresh: Int = 0,
): State<MultilinkStatus> {
    val status = remember(multilink, enabled, tunnelRunning) { mutableStateOf(MultilinkStatus()) }
    LaunchedEffect(status, visible, refresh) {
        if (!enabled || !tunnelRunning) return@LaunchedEffect
        while (true) {
            status.value = withContext(Dispatchers.IO) { multilink.status() }
            // A host that composes outside a window always gets its frame, so it has to say that nobody is looking.
            if (!visible) break
            delay(MultilinkStatusEveryMillis)
            // An app out of sight draws no frames, so Core is not asked for a page nobody sees.
            withFrameNanos {}
        }
    }
    return status
}

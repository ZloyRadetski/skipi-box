// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.delay

/** `HH:MM:SS`; hours grow past two digits instead of wrapping. */
internal fun formatSessionDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    val h = if (hours < 10) "0$hours" else "$hours"
    val m = if (minutes < 10) "0$minutes" else "$minutes"
    val s = if (seconds < 10) "0$seconds" else "$seconds"
    return "$h:$m:$s"
}

/**
 * Seconds of the current session. The host's start of the connection wins; only a host that cannot
 * say when the connection began makes this screen count from when it appeared.
 */
internal fun sessionDurationSeconds(connectedSince: TimeMark?, screenAppeared: TimeMark): Long =
    (connectedSince ?: screenAppeared).elapsedNow().inWholeSeconds

/**
 * The ticking state is returned unread: the panel must not read it, so the one-second tick
 * recomposes only the text that shows it instead of the whole connection panel.
 */
@Composable
internal fun rememberSessionDuration(connected: Boolean, connectedSince: TimeMark?): State<String>? {
    if (!connected) return null
    return produceState(initialValue = formatSessionDuration(sessionDurationSeconds(connectedSince, TimeSource.Monotonic.markNow())), connected, connectedSince) {
        val screenAppeared = TimeSource.Monotonic.markNow()
        while (true) {
            value = formatSessionDuration(sessionDurationSeconds(connectedSince, screenAppeared))
            delay(1000)
            // An app out of sight draws no frames: without this wait the timer woke the phone every second.
            withFrameNanos {}
        }
    }
}

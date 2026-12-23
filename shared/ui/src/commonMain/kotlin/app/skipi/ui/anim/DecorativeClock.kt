// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.anim

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay

/**
 * How often decorative animations (breathing background, connection waves) advance. An animation driven by the
 * frame clock redraws the whole window on every frame of the display (60 to 144 times a second), which kept a
 * connected window at a fifth of a CPU core; these slow movements look the same at 25 frames a second.
 */
const val DecorativeFrameMillis = 40L

/**
 * The step of the frames decorations share, see [nextTickDelayMillis]. A sleep of [DecorativeFrameMillis] plus the wait
 * for the display really gave 20 frames a second at 60 Hz; a shared step of 40 ms would give 25, so it is 50 ms.
 */
const val SharedDecorativeFrameMillis = 50L

/**
 * Whether decorations may move. A host sets false while its window is out of sight or out of use (behind another
 * window, minimized, hidden): Compose on the desktop draws the whole window again for every frame anything asks for,
 * so a decoration ticking there kept the window busy while the person worked elsewhere.
 */
val LocalDecorativeMotion = compositionLocalOf { true }

/** Whether the person or the system asked for less motion: decorations then stand still. */
val LocalReduceMotion = compositionLocalOf { false }

/**
 * How long a decoration that drew at [frameMillis] sleeps before it asks for its next frame: up to the next multiple
 * of [period] on the frame clock, not a whole [period]. Loops that started at different moments then wake for the same
 * display frames; each on its own phase, their redraws added up. The grid is kept on average on any display.
 */
fun nextTickDelayMillis(frameMillis: Long, period: Long): Long = period - frameMillis.mod(period)

/**
 * Milliseconds this clock has run while enabled, advancing in small steps; it rests at 0 while
 * disabled. While [LocalDecorativeMotion] is false it holds its time and asks for no frames, and it goes on from there.
 * With [shareFrames] the clock ticks every [SharedDecorativeFrameMillis] together with the others; without it, [DecorativeFrameMillis] after its last frame.
 */
@Composable
fun rememberDecorativeClock(enabled: Boolean, shareFrames: Boolean = true): State<Long> {
    val clock = remember { mutableLongStateOf(0L) }
    val moving = LocalDecorativeMotion.current
    LaunchedEffect(enabled, moving) {
        if (!enabled) {
            clock.longValue = 0L
            return@LaunchedEffect
        }
        if (!moving) return@LaunchedEffect
        // Time comes from the frame clock itself, so it also follows a test or a paused frame clock.
        val resumedAt = clock.longValue
        var startedAtNanos = -1L
        while (true) {
            var frameMillis = 0L
            // Waiting for a frame means a stopped or covered window costs nothing.
            withFrameNanos { nanos ->
                if (startedAtNanos < 0L) startedAtNanos = nanos
                // Rounded up: rounded down, the sleep ended just past the grid point and missed the frame on it.
                frameMillis = (nanos + 999_999L) / 1_000_000L
                clock.longValue = resumedAt + (nanos - startedAtNanos) / 1_000_000L
            }
            delay(if (shareFrames) nextTickDelayMillis(frameMillis, SharedDecorativeFrameMillis) else DecorativeFrameMillis)
        }
    }
    return clock
}

/** 0 to 1 over [durationMillis], then back to 0 over the next [durationMillis], and so on. */
fun pulseFraction(elapsedMillis: Long, durationMillis: Int, easing: Easing = FastOutSlowInEasing): Float {
    if (durationMillis <= 0) return 0f
    val phase = (elapsedMillis.coerceAtLeast(0L) % (2L * durationMillis)).toFloat() / durationMillis
    val linear = if (phase <= 1f) phase else 2f - phase
    return easing.transform(linear.coerceIn(0f, 1f))
}

/**
 * Progress 0 to 1 of an animation that waits [delayMillis], travels for [durationMillis] and starts over; it
 * stays at 0 during the wait. One period is [delayMillis] plus [durationMillis].
 */
fun restartProgress(elapsedMillis: Long, durationMillis: Int, delayMillis: Int, easing: Easing): Float {
    if (durationMillis <= 0) return 0f
    val period = (delayMillis + durationMillis).toLong()
    val inPeriod = elapsedMillis.coerceAtLeast(0L) % period
    if (inPeriod < delayMillis) return 0f
    return easing.transform(((inPeriod - delayMillis).toFloat() / durationMillis).coerceIn(0f, 1f))
}

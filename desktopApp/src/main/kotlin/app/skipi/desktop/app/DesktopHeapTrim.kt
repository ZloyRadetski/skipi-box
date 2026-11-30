// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import kotlinx.coroutines.delay

/** The first check waits until the start has settled (window drawn, warm-up garbage dead), before the working-set trim. */
internal const val DesktopHeapTrimFirstDelayMillis = 12_000L
internal const val DesktopHeapTrimIntervalMillis = 60_000L
internal const val DesktopHeapTrimExcessBytes = 32L * 1_024L * 1_024L

/**
 * True when the committed heap is well above what was live right after the last trim. The serial collector's old
 * generation also holds promoted garbage that the runtime reports as used, so "committed minus used" stayed small after
 * a start burst (190 MB committed for ~40 MB of live data) and the heap was never given back. A large live set gets half
 * of itself as room, so it is not collected again every minute.
 */
internal fun shouldTrimHeap(committedBytes: Long, liveAfterLastTrimBytes: Long, excessBytes: Long = DesktopHeapTrimExcessBytes): Boolean =
    committedBytes - liveAfterLastTrimBytes >= maxOf(excessBytes, liveAfterLastTrimBytes / 2)

/**
 * The serial collector keeps what a burst made it commit until a full collection runs (G1's periodic collection did
 * this on its own, at ~65 MB of permanent bookkeeping). Soon after the start, and then once a minute while the window
 * is away, the space is given back when there is a lot of it; what is used right after that collection is the live data
 * the next check compares with. A full collection stops every thread for 35-115 ms, so after the start none runs while
 * the window is in use.
 */
internal suspend fun runDesktopHeapTrim(
    readCommitted: () -> Long = { Runtime.getRuntime().totalMemory() },
    readUsed: () -> Long = { Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() } },
    trim: () -> Unit = System::gc,
    isInBackground: () -> Boolean = { true },
    firstDelayMillis: Long = DesktopHeapTrimFirstDelayMillis,
    intervalMillis: Long = DesktopHeapTrimIntervalMillis,
    excessBytes: Long = DesktopHeapTrimExcessBytes,
) {
    var liveAfterLastTrim = 0L
    delay(firstDelayMillis)
    var startBurst = true
    while (true) {
        if ((startBurst || isInBackground()) && shouldTrimHeap(readCommitted(), liveAfterLastTrim, excessBytes)) {
            trim()
            liveAfterLastTrim = readUsed()
        }
        startBurst = false
        delay(intervalMillis)
    }
}

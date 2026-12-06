// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Skia's pictures, images and surfaces live in native memory and are freed only when the collector finds their small
// Java wrappers dead. The Java heap hardly grows meanwhile, so nothing collected them: after resizing the window the
// process kept ~90 MB more than one collection gave back. Measured on an isolated copy: 745 -> 653 MB.
class DesktopNativeMemorySettleTest {
    private val mb = 1_024L * 1_024L

    private fun activity(
        privateBytes: Long = 700 * mb,
        baselineBytes: Long = 500 * mb,
        quietForMillis: Long = NativeSettleQuietMillis,
        sinceLastSettleMillis: Long = NativeSettleMinGapMillis,
    ) = NativeMemoryActivity(privateBytes, baselineBytes, quietForMillis, sinceLastSettleMillis)

    @Test
    fun aLargeGrowthIsCollectedOnceThePersonHasPaused() {
        assertTrue(shouldSettleNativeMemory(activity()))
    }

    @Test
    fun aSmallGrowthIsLeftAlone() {
        assertFalse(shouldSettleNativeMemory(activity(privateBytes = 500 * mb + NativeSettleGrowthBytes - 1)))
        assertTrue(shouldSettleNativeMemory(activity(privateBytes = 500 * mb + NativeSettleGrowthBytes)))
    }

    @Test
    fun nothingIsCollectedWhileThePersonIsStillResizingOrClicking() {
        // A full collection stops the interface for tens of milliseconds: never in the middle of a drag.
        assertFalse(shouldSettleNativeMemory(activity(quietForMillis = NativeSettleQuietMillis - 1)))
    }

    @Test
    fun collectionsAreSpacedOut() {
        assertFalse(shouldSettleNativeMemory(activity(sinceLastSettleMillis = NativeSettleMinGapMillis - 1)))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun theRunnerCollectsAfterAPauseAndMeasuresFromWhatIsLeft() = runTest {
        var private = 500 * mb
        var lastInput = 0L
        val collections = mutableListOf<Long>()
        val job = launch {
            runDesktopNativeMemorySettle(
                readPrivateBytes = { private },
                lastInputAtMillis = { lastInput },
                settle = { collections += currentTime; private -= 150 * mb },
                nowMillis = { currentTime },
                pollMillis = 1_000L,
            )
        }
        advanceTimeBy(5_000L)
        assertEquals(emptyList(), collections, "nothing had grown")

        // A burst of resizing: memory grows while input keeps coming.
        private = 800 * mb
        lastInput = currentTime
        advanceTimeBy(NativeSettleQuietMillis - 500L)
        assertEquals(emptyList(), collections, "collected during the drag")

        advanceTimeBy(1_500L)
        assertEquals(1, collections.size, "no collection after the pause")

        // 650 MB is now the baseline: the same amount again is not growth.
        advanceTimeBy(NativeSettleMinGapMillis * 2)
        assertEquals(1, collections.size, "collected again without growth")

        private = 650 * mb + NativeSettleGrowthBytes
        advanceTimeBy(2_000L)
        assertEquals(2, collections.size, "a new growth was not collected")
        job.cancel()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aSystemWithoutAReadingIsLeftAlone() = runTest {
        var collected = false
        val job = launch {
            runDesktopNativeMemorySettle(
                readPrivateBytes = { null },
                lastInputAtMillis = { 0L },
                settle = { collected = true },
                nowMillis = { currentTime },
            )
        }
        advanceTimeBy(NativeSettleMinGapMillis * 4)
        assertFalse(collected)
        job.cancel()
    }

    @Test
    fun decorationsMoveOnlyInAWindowThatIsShownFocusedAndAllowedToAnimate() {
        assertTrue(desktopDecorativeMotion(shown = true, minimized = false, focused = true, systemAnimations = true))
        assertFalse(desktopDecorativeMotion(shown = false, minimized = false, focused = true, systemAnimations = true))
        assertFalse(desktopDecorativeMotion(shown = true, minimized = true, focused = true, systemAnimations = true))
        assertFalse(desktopDecorativeMotion(shown = true, minimized = false, focused = false, systemAnimations = true))
        assertFalse(desktopDecorativeMotion(shown = true, minimized = false, focused = true, systemAnimations = false))
    }

    // Linux: the anonymous resident memory (RssAnon, and what of it went to swap) is what the native heap and Skia
    // take; files mapped in are not counted.
    @Test
    fun linuxPrivateMemoryIsTheAnonymousResidentSetOfProcStatus() {
        val status = """
            Name:   java
            VmRSS:    812344 kB
            RssAnon:          604120 kB
            RssFile:          201004 kB
            VmSwap:        2048 kB
        """.trimIndent()
        assertEquals((604_120L + 2_048L) * 1_024L, linuxPrivateBytes(status))
        assertEquals(604_120L * 1_024L, linuxPrivateBytes("RssAnon:\t604120 kB"))
        assertEquals(null, linuxPrivateBytes("VmRSS: 1 kB"))
    }

    // GNOME: gsettings org.gnome.desktop.interface enable-animations; macOS: Accessibility > Display > Reduce motion.
    @Test
    fun theSystemsAnimationSettingIsReadFromItsOwnAnswer() {
        assertEquals(false, gnomeAnimationsEnabled("false\n"))
        assertEquals(true, gnomeAnimationsEnabled("true"))
        assertEquals(null, gnomeAnimationsEnabled("No such schema"))
        assertEquals(false, macAnimationsEnabled("1\n"))
        assertEquals(true, macAnimationsEnabled("0"))
        assertEquals(null, macAnimationsEnabled("The domain/default pair does not exist"))
    }
}

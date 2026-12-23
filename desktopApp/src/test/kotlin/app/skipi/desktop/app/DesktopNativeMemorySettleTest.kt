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
    fun whatAFewPageSwitchesLeaveIsCollectedInThePauseAfterThem() {
        // Going through the pages leaves 40-50 MB of dead pictures; with a limit of 64 MB they stayed for minutes.
        assertTrue(shouldSettleNativeMemory(activity(privateBytes = 540 * mb)))
        assertFalse(shouldSettleNativeMemory(activity(privateBytes = 540 * mb, quietForMillis = 0L)))
    }

    @Test
    fun aSmallGrowthIsLeftAlone() {
        assertFalse(shouldSettleNativeMemory(activity(privateBytes = 500 * mb + NativeSettleGrowthBytes - 1)))
        assertTrue(shouldSettleNativeMemory(activity(privateBytes = 500 * mb + NativeSettleGrowthBytes)))
    }

    @Test
    fun ordinaryGrowthIsNotCollectedWhileThePersonIsStillResizingOrClicking() {
        // A full collection stops the interface for tens of milliseconds: not in the middle of a drag.
        assertFalse(shouldSettleNativeMemory(activity(privateBytes = 500 * mb + NativeSettleGrowthBytes, quietForMillis = NativeSettleQuietMillis - 1)))
    }

    // Without a bound, memory grew for as long as the mouse kept moving: a live app reached 540 MB in its first minutes
    // where isolated copies peak at 270-335 MB, and its native heap stayed mostly free space afterwards.
    @Test
    fun aVeryLargeGrowthIsCollectedEvenWhileThePersonIsBusy() {
        val busy = activity(privateBytes = 500 * mb + NativeSettleBusyGrowthBytes, quietForMillis = 0L)
        assertTrue(shouldSettleNativeMemory(busy))
        assertFalse(shouldSettleNativeMemory(busy.copy(privateBytes = busy.privateBytes - 1)))
        // Fast growth is not held to the long gap: 20 seconds of it is another ~160 MB.
        assertTrue(shouldSettleNativeMemory(busy.copy(sinceLastSettleMillis = NativeSettleBusyMinGapMillis)))
        assertFalse(shouldSettleNativeMemory(busy.copy(sinceLastSettleMillis = NativeSettleBusyMinGapMillis - 1)))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun growthUnderEndlessInputStaysBounded() = runTest {
        var private = 200 * mb
        var peak = 0L
        val job = launch {
            runDesktopNativeMemorySettle(
                readPrivateBytes = { private += 8 * mb; peak = maxOf(peak, private); private },
                lastInputAtMillis = { currentTime },
                settle = { private = 200 * mb },
                nowMillis = { currentTime },
                pollMillis = 1_000L,
            )
        }
        advanceTimeBy(300_000L)
        job.cancel()
        assertTrue(peak <= 200 * mb + NativeSettleBusyGrowthBytes + 5 * 8 * mb, "grew to ${peak / mb} MB")
    }

    @Test
    fun collectionsAreSpacedOut() {
        val ordinary = activity(privateBytes = 500 * mb + NativeSettleGrowthBytes)
        assertTrue(shouldSettleNativeMemory(ordinary))
        assertFalse(shouldSettleNativeMemory(ordinary.copy(sinceLastSettleMillis = NativeSettleMinGapMillis - 1)))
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
        private = 500 * mb + NativeSettleBusyGrowthBytes - mb
        lastInput = currentTime
        advanceTimeBy(NativeSettleQuietMillis - 500L)
        assertEquals(emptyList(), collections, "collected during the drag")

        advanceTimeBy(1_500L)
        assertEquals(1, collections.size, "no collection after the pause")

        // What is left is now the baseline: the same amount again is not growth.
        advanceTimeBy(NativeSettleMinGapMillis * 2)
        assertEquals(1, collections.size, "collected again without growth")

        private += NativeSettleGrowthBytes
        advanceTimeBy(2_000L)
        assertEquals(2, collections.size, "a new growth was not collected")
        job.cancel()
    }

    // The allocator kept what a collection freed: 36 MB in use and still 399 MB resident until the once-a-minute trim.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun whatACollectionFreedIsHandedBackBeforeTheNewBaselineIsRead() = runTest {
        var private = 200 * mb
        val events = mutableListOf<String>()
        val job = launch {
            runDesktopNativeMemorySettle(
                readPrivateBytes = { private },
                lastInputAtMillis = { 0L },
                settle = { events += "collect@$currentTime" },
                release = { events += "release@$currentTime"; private = 200 * mb },
                nowMillis = { currentTime },
                pollMillis = 1_000L,
            )
        }
        advanceTimeBy(5_500L)
        private = 400 * mb
        advanceTimeBy(1_000L)
        assertEquals(listOf("collect@6000"), events)
        // The cleaner thread needs a moment to free the wrappers' memory, so the hand-back comes with the next poll.
        advanceTimeBy(1_000L)
        assertEquals(listOf("collect@6000", "release@7000"), events)

        private = 200 * mb + NativeSettleGrowthBytes
        advanceTimeBy(NativeSettleMinGapMillis + 1_000L)
        assertEquals(4, events.size, "the baseline was read before the hand-back: $events")
        job.cancel()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aHiddenWindowSettlesOnceAndThenSleepsUntilItIsShownAgain() = runTest {
        var hidden = false
        var reads = 0
        var collections = 0
        var releases = 0
        var shown = kotlinx.coroutines.CompletableDeferred<Unit>()
        val job = launch {
            runDesktopNativeMemorySettle(
                readPrivateBytes = { reads++; 200 * mb },
                lastInputAtMillis = { 0L },
                settle = { collections++ },
                release = { releases++ },
                nowMillis = { currentTime },
                pollMillis = 1_000L,
                isHidden = { hidden },
                awaitShown = { shown.await() },
            )
        }
        advanceTimeBy(10_000L)
        assertEquals(0, collections, "a shown window that has not grown is left alone")

        hidden = true
        advanceTimeBy(10_000L)
        assertEquals(1, collections)
        assertEquals(1, releases)
        val readsAsleep = reads
        advanceTimeBy(600_000L)
        assertEquals(readsAsleep, reads, "it kept waking while hidden")
        assertEquals(1, collections)

        hidden = false
        shown.complete(Unit)
        advanceTimeBy(5_000L)
        assertTrue(reads > readsAsleep, "it did not wake up with the window")
        job.cancel()
    }

    @Test
    fun theAllocatorHandsBackFreedMemoryOnLinux() {
        if (desktopOsOf(System.getProperty("os.name").orEmpty()) != DesktopOs.Linux) return
        assertTrue(releaseFreeNativeMemory(), "malloc_trim was not called")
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

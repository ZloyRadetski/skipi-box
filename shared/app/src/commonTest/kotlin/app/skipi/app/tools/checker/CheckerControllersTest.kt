// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import features.tools.reachability.CheckerCountry
import features.tools.reachability.NetworkVerdict
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CheckerControllersTest {
    private val report = ConnectionReport(
        country = CheckerCountry.Russia,
        verdict = NetworkVerdict.Open,
        scores = emptyMap(),
        services = emptyList(),
        sites = emptyList(),
        tunnel = true,
    )

    @Test
    fun aCheckReportsProgressAndKeepsTheLastReportWhileTheNextRuns() = runTest {
        val gate = CompletableDeferred<Unit>()
        var runs = 0
        val controller = ConnectionCheckController(TestScope(StandardTestDispatcher(testScheduler))) { onProgress ->
            runs++
            onProgress(1, 4)
            if (runs == 2) gate.await()
            report
        }

        controller.start()
        assertTrue(controller.state.value.running)
        testScheduler.runCurrent()
        assertEquals(report, controller.state.value.report)
        assertFalse(controller.state.value.running)

        controller.start()
        testScheduler.runCurrent()
        assertEquals(CheckProgress(1, 4), controller.state.value.progress)
        assertEquals(report, controller.state.value.report)

        controller.stop()
        assertFalse(controller.state.value.running)
        assertNull(controller.state.value.progress)
        assertEquals(report, controller.state.value.report)
    }

    @Test
    fun aFailedCheckSaysWhy() = runTest {
        val controller = ConnectionCheckController(TestScope(StandardTestDispatcher(testScheduler))) { error("lists missing") }
        controller.start()
        testScheduler.runCurrent()
        assertEquals("lists missing", controller.state.value.failure)
        assertFalse(controller.state.value.running)
    }

    @Test
    fun aSearchShowsEachServerAsItIsCheckedAndStopKeepsWhatWasFound() = runTest {
        val gate = CompletableDeferred<Unit>()
        val controller = ServerSearchController(TestScope(StandardTestDispatcher(testScheduler))) { serverIds, _, onResult ->
            onResult(ServerSearchResult(serverIds.first(), SearchOutcome.Fits(70)))
            gate.await()
        }
        val target = SearchTarget("gemini", "Gemini", "https://gemini.google.com/")

        controller.start(listOf(1, 2, 3), listOf(target))
        testScheduler.runCurrent()
        val running = controller.state.value
        assertTrue(running.running)
        assertEquals(3, running.total)
        assertEquals(listOf(ServerSearchResult(1, SearchOutcome.Fits(70))), running.results)
        assertEquals(listOf(target), running.targets)

        controller.stop()
        assertFalse(controller.state.value.running)
        assertEquals(1, controller.state.value.results.size)
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopRestartTest {
    private val events = mutableListOf<String>()

    private suspend fun restart(
        launcher: Result<String> = Result.success("/opt/My Apps/SKIPI"),
        connected: Boolean = false,
        stop: Result<Unit> = Result.success(Unit),
        start: Result<Unit> = Result.success(Unit),
    ): Result<Unit> = restartDesktopApplication(
        launcher = launcher,
        processId = 4242,
        connected = connected,
        stopTunnel = { events += "stop"; stop },
        start = { command -> events += "start $command"; start },
        exit = { events += "exit" },
        reconnect = { events += "reconnect" },
    )

    @Test
    fun theNewCopyWaitsForThisProcessAndAPathWithSpacesStaysOneArgument() {
        assertEquals(
            listOf("/opt/My Apps/SKIPI", "--wait-for-pid", "4242"),
            desktopRestartCommand("/opt/My Apps/SKIPI", processId = 4242, connect = false),
        )
    }

    @Test
    fun theNewCopyShowsItsWindowAndConnectsAgainOnlyAfterAConnectedOne() {
        val connected = parseDesktopLaunchArgs(desktopRestartCommand("SKIPI", 4242, connect = true).drop(1))
        assertEquals(4242L, connected.waitForPid)
        assertTrue(connected.connect)
        assertFalse(connected.hidden)
        // Not a skipi:// link: those are refused while external control is off.
        assertTrue(connected.links.isEmpty())

        assertFalse(parseDesktopLaunchArgs(desktopRestartCommand("SKIPI", 4242, connect = false).drop(1)).connect)
        assertFalse(parseDesktopLaunchArgs(listOf("--connect")).connect)
    }

    @Test
    fun theTunnelIsStoppedBeforeTheNewCopyStartsAndThisOneLeavesLast() = runTest {
        assertTrue(restart(connected = true).isSuccess)
        assertEquals(
            listOf("stop", "start ${desktopRestartCommand("/opt/My Apps/SKIPI", 4242, connect = true)}", "exit"),
            events,
        )
    }

    @Test
    fun withoutALauncherNothingIsStopped() = runTest {
        assertTrue(restart(launcher = Result.failure(IllegalStateException("java"))).isFailure)
        assertEquals(emptyList(), events)
    }

    @Test
    fun aTunnelThatDoesNotStopKeepsTheAppRunning() = runTest {
        assertTrue(restart(connected = true, stop = Result.failure(IllegalStateException("busy"))).isFailure)
        assertEquals(listOf("stop"), events)
    }

    @Test
    fun aCopyThatDoesNotStartKeepsTheAppRunningAndBringsTheConnectionBack() = runTest {
        val refused = Result.failure<Unit>(IllegalStateException("no file"))
        assertTrue(restart(connected = true, start = refused).isFailure)
        assertEquals("reconnect", events.last())
        assertFalse("exit" in events)

        events.clear()
        assertTrue(restart(connected = false, start = refused).isFailure)
        assertFalse("reconnect" in events)
        assertFalse("exit" in events)
    }

    @Test
    fun aRestartIsPendingOnlyWhileTheChoiceDiffersFromTheRunningRenderer() {
        assertTrue(graphicsRestartPending(atStart = false, chosen = true))
        assertTrue(graphicsRestartPending(atStart = true, chosen = false))
        // Switched back: this process already draws that way.
        assertFalse(graphicsRestartPending(atStart = true, chosen = true))
        assertFalse(graphicsRestartPending(atStart = false, chosen = false))
        // The choice could not be read at the start, so there is nothing to compare with.
        assertFalse(graphicsRestartPending(atStart = null, chosen = true))
    }
}

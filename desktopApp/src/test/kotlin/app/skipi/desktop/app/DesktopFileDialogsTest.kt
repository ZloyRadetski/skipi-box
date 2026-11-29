// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * CRIT-03: a modal file dialog runs its own event loop. Shown from a coroutine on the UI dispatcher it re-enters
 * that dispatcher and crashes, so every dialog (and the file work after it) goes through one off-UI entry point.
 */
class DesktopFileDialogsTest {
    @Test
    fun theDialogRunsOffTheCallingThreadAndReturnsItsChoice() = runBlocking<Unit> {
        val uiThread = Executors.newSingleThreadExecutor { task -> Thread(task, "fake-ui-thread") }
        try {
            var shownOn = ""
            val chosen = withContext(uiThread.asCoroutineDispatcher()) {
                runDesktopFileDialog {
                    shownOn = Thread.currentThread().name
                    "profile.conf"
                }
            }

            assertEquals("profile.conf", chosen)
            assertFalse(shownOn.startsWith("fake-ui-thread"), "the dialog was shown on $shownOn")
        } finally {
            uiThread.shutdown()
        }
    }
}

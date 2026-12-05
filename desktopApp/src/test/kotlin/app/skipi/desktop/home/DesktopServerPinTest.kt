// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopServerPinTest {
    private fun library(pinned: Set<Int>) = DesktopServerLibrary(
        servers = listOf(DesktopStoredProxyServer(1, "{}"), DesktopStoredProxyServer(2, "{}")),
        pinnedServerIds = pinned,
    )

    @Test
    fun pinsAreSavedAndPinsOfMissingServersAreDropped() {
        val path = Files.createTempDirectory("skipi-pins").resolve("servers.json")
        DesktopServerLibraries.save(path, library(setOf(2, 9))).getOrThrow()
        assertEquals(setOf(2), DesktopServerLibraries.load(path).getOrThrow().pinnedServerIds)
    }

    @Test
    fun removingAPinnedServerRemovesItsPin() {
        assertEquals(setOf(2), DesktopServerLibraries.remove(library(setOf(1, 2)), 1).pinnedServerIds)
    }
}

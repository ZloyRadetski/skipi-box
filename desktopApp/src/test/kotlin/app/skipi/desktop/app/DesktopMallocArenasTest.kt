// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopMallocArenasTest {
    @Test
    fun linuxCapsGlibcArenasWhenNobodyChoseALimit() {
        assertEquals(DesktopMallocArenaLimit, mallocArenaLimitAtStart(DesktopOs.Linux) { null })
    }

    @Test
    fun theLimitIsSmall() {
        // A running instance had 22 arenas holding 125 MB; two kept the window's start ~40 MB smaller.
        assertEquals(2, DesktopMallocArenaLimit)
    }

    @Test
    fun aLimitTheUserSetInTheEnvironmentWins() {
        assertNull(mallocArenaLimitAtStart(DesktopOs.Linux) { name -> "8".takeIf { name == "MALLOC_ARENA_MAX" } })
    }

    @Test
    fun anEmptyEnvironmentValueIsNoChoice() {
        assertEquals(DesktopMallocArenaLimit, mallocArenaLimitAtStart(DesktopOs.Linux) { name -> " ".takeIf { name == "MALLOC_ARENA_MAX" } })
    }

    @Test
    fun otherSystemsHaveNoGlibcToTune() {
        assertNull(mallocArenaLimitAtStart(DesktopOs.Windows) { null })
        assertNull(mallocArenaLimitAtStart(DesktopOs.Mac) { null })
    }
}

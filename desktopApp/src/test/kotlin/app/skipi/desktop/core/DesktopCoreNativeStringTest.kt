// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import kotlin.test.Test
import kotlin.test.assertEquals

/** CRIT-02: Core may answer NULL (LastError after a cleared or raced error); reading it must not crash the JVM. */
class DesktopCoreNativeStringTest {
    @Test
    fun aNullStringReadsAsEmptyAndIsNotFreed() {
        val freed = mutableListOf<MemorySegment>()

        val text = readOwnedCoreString(MemorySegment.NULL) { freed += it }

        assertEquals("", text)
        assertEquals(emptyList<MemorySegment>(), freed)
    }

    @Test
    fun aStringIsCopiedAndFreedOnce() {
        Arena.ofConfined().use { arena ->
            val native = arena.allocateFrom("native error")
            val freed = mutableListOf<Long>()

            val text = readOwnedCoreString(native) { freed += it.address() }

            assertEquals("native error", text)
            assertEquals(listOf(native.address()), freed)
        }
    }
}

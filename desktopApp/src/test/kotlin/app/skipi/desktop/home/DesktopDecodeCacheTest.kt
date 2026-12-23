// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopDecodeCacheTest {
    private val decodes = AtomicInteger()
    private fun cache(capacity: Int) = DesktopDecodeCache<String>(capacity) { decodes.incrementAndGet(); it }

    @Test
    fun aCacheSizedToTheLibraryDoesNotDecodeItAgainOnTheNextPass() {
        // A pass over more servers than the cache holds evicted every entry just before it was asked for again.
        val cache = cache(capacity = 4)
        val library = List(10) { "server-$it" }
        cache.reserve(library.size)

        repeat(3) { library.forEach(cache::get) }

        assertEquals(10, decodes.get())
    }

    @Test
    fun reservingLessNeverShrinksTheCache() {
        val cache = cache(capacity = 4)
        cache.reserve(1)
        val library = List(4) { "server-$it" }

        repeat(2) { library.forEach(cache::get) }

        assertEquals(4, decodes.get())
    }

    @Test
    fun everyLibraryReservesRoomForAllItsServers() {
        val size = 5_000

        DesktopServerLibrary(servers = List(size) { DesktopStoredProxyServer(id = it + 1, serverJson = "server-$it") })

        assertTrue(DesktopStoredProxyServerCache.capacity >= size)
    }
}

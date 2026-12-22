// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import java.io.File
import java.io.DataInputStream
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FlagLruCacheTest {
    @Test
    fun evictsLeastRecentlyUsedBeyondCapacity() = runBlocking {
        val cache = FlagLruCache(capacity = 2)
        cache.put("US", null)
        cache.put("DE", null)
        cache.lookup("US") // US becomes most recent
        cache.put("FR", null)
        assertEquals(2, cache.size())
        assertTrue(cache.lookup("US").first)
        assertFalse(cache.lookup("DE").first)
        assertTrue(cache.lookup("FR").first)
    }

    @Test
    fun remembersMissingFlagAsNull() = runBlocking {
        val cache = FlagLruCache(capacity = 3)
        cache.put("XX", null)
        val (hit, value) = cache.lookup("XX")
        assertTrue(hit)
        assertEquals<ImageBitmap?>(null, value)
    }

    // The pictures are 160 px wide, ~60 KB decoded. The limit was above the number of bundled flags, so nothing was
    // ever dropped and a long list of countries kept all of them (15 MB).
    @Test
    fun aFullCacheOfTheLargestBundledFlagsStaysSmall() {
        val flags = File("src/commonMain/composeResources/files/flags").listFiles { file -> file.extension == "png" }.orEmpty()
        assertTrue(flags.isNotEmpty(), "no bundled flags found")
        val decodedBytes = flags.map { file ->
            file.inputStream().use { input -> DataInputStream(input).run { skipNBytes(16); readInt().toLong() * readInt() * 4 } }
        }.sortedDescending()
        val worstCase = decodedBytes.take(FLAG_CACHE_CAPACITY).sum()
        assertTrue(worstCase <= 6L * 1_024 * 1_024, "a full cache takes ${worstCase / 1_024} KB")
    }
}

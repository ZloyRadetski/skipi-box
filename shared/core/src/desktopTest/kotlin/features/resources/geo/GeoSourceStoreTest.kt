// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeoSourceStoreTest {
    private val v1 = geoDat(geoEntry("RU", 40_000), geoEntry("GOOGLE", 30_000))
    private val v2 = geoDat(geoEntry("RU", 41_000), geoEntry("GOOGLE", 30_000), geoEntry("NEW", 10))

    @Test
    fun aFileIsKeptCompressedAndReadBackWhole() = withRoot { root ->
        val store = GeoSourceStore(root)
        val saved = assertIs<GeoSourceStore.PutResult.Saved>(store.put("k", "https://x/geosite.dat", ByteArrayInputStream(v1)))

        assertEquals(listOf("ru", "google"), saved.entry.codes)
        assertEquals(v1.size.toLong(), saved.entry.size)
        assertContentEquals(v1, store.open("k")!!.use { it.readBytes() })
        // The data is stored gzip-compressed: far smaller than the file itself.
        assertTrue(root.walk().filter { it.isFile && it.name.endsWith(".gz") }.sumOf { it.length() } < v1.size / 4)
    }

    @Test
    fun theSameContentAgainChangesNothing() = withRoot { root ->
        val store = GeoSourceStore(root)
        val first = assertIs<GeoSourceStore.PutResult.Saved>(store.put("k", "o", ByteArrayInputStream(v1)))
        val again = store.put("k", "o", ByteArrayInputStream(v1), etag = "\"e2\"")

        val unchanged = assertIs<GeoSourceStore.PutResult.Unchanged>(again)
        assertEquals(first.entry.version, unchanged.entry.version)
        assertEquals("\"e2\"", store.get("k")!!.etag)
    }

    @Test
    fun somethingThatIsNotAGeoFileIsRefusedAndTheLastGoodOneStays() = withRoot { root ->
        val store = GeoSourceStore(root)
        store.put("k", "o", ByteArrayInputStream(v1))

        val refused = store.put("k", "o", ByteArrayInputStream("<html>rate limited</html>".encodeToByteArray()))

        assertIs<GeoSourceStore.PutResult.Rejected>(refused)
        assertContentEquals(v1, store.open("k")!!.use { it.readBytes() })
        assertEquals(1, root.walk().count { it.isFile && it.name.endsWith(".gz") })
    }

    @Test
    fun aVersionThatLostACategoryInUseIsRefused() = withRoot { root ->
        val store = GeoSourceStore(root)
        store.put("k", "o", ByteArrayInputStream(v1))

        val refused = store.put("k", "o", ByteArrayInputStream(geoDat(geoEntry("GOOGLE", 10))), mustKeep = setOf("ru", "google"))

        assertEquals(setOf("ru"), assertIs<GeoSourceStore.PutResult.Rejected>(refused).lostCodes)
        assertEquals(listOf("ru", "google"), store.get("k")!!.codes)
    }

    @Test
    fun aNewVersionReplacesTheOldOneAndOutlivesTheStore() = withRoot { root ->
        GeoSourceStore(root).apply {
            put("k", "o", ByteArrayInputStream(v1))
            put("k", "o", ByteArrayInputStream(v2), etag = "e", lastModified = "lm")
        }

        val reopened = GeoSourceStore(root)
        val entry = reopened.get("k")!!
        assertEquals(listOf("ru", "google", "new"), entry.codes)
        assertEquals("e", entry.etag)
        assertEquals("lm", entry.lastModified)
        assertContentEquals(v2, reopened.open("k")!!.use { it.readBytes() })
        assertEquals(1, root.walk().count { it.isFile && it.name.endsWith(".gz") })
    }

    @Test
    fun aRemovedSourceLeavesNothingBehind() = withRoot { root ->
        val store = GeoSourceStore(root)
        store.put("a", "o", ByteArrayInputStream(v1))
        store.put("b", "o", ByteArrayInputStream(v2))

        store.remove("a")

        assertEquals(setOf("b"), store.keys())
        assertNull(store.open("a"))
        assertEquals(1, root.walk().count { it.isFile && it.name.endsWith(".gz") })
    }

    @Test
    fun theKeyOfALinkIgnoresSpacesAndTheCaseOfItsHost() {
        assertEquals(
            GeoSourceStore.keyOfUrl("https://GitHub.com/a/geosite.dat"),
            GeoSourceStore.keyOfUrl(" https://github.com/a/geosite.dat "),
        )
        assertTrue(GeoSourceStore.keyOfUrl("https://github.com/a/geosite.dat") != GeoSourceStore.keyOfUrl("https://github.com/A/geosite.dat"))
    }

    private fun withRoot(block: (File) -> Unit) {
        val root = Files.createTempDirectory("geo-store").toFile()
        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import features.resources.ResourceFileLoyalsoldierGeoSiteUrl
import features.resources.ResourceFileV2FlyGeoIpOnlyCnPrivateUrl
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import features.resources.runtime.ResourceFileValidators
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeoLibraryTest {
    private val bundled = geoDat(geoEntry("RU", 100), geoEntry("GOOGLE", 50))
    private val newer = geoDat(geoEntry("RU", 120), geoEntry("GOOGLE", 50), geoEntry("NEW", 1))
    private val loyalsoldier = GeoLibrary.urlSource(ResourceFileLoyalsoldierGeoSiteUrl)

    private class Assets(val files: Map<String, ByteArray>) {
        val opened = mutableListOf<String>()
        fun open(path: String): InputStream? = files[path]?.let { opened += path; ByteArrayInputStream(it) }
    }

    @Test
    fun aBundledFileServesItsLinkUntilSomethingIsDownloaded() = withRoot { root ->
        val assets = Assets(mapOf("geo/loyalsoldier/geosite.dat.xz" to xz(bundled)))
        val library = GeoLibrary(root, assets::open)

        assertEquals(sha256(bundled), library.version(loyalsoldier))
        assertEquals(listOf("ru", "google"), library.codes(loyalsoldier))
        assertContentEquals(bundled, library.open(loyalsoldier)!!.use { it.readBytes() })
    }

    @Test
    fun theCategoriesOfABundledFileComeFromItsListWithoutUnpackingIt() = withRoot { root ->
        val assets = Assets(
            mapOf(
                "geo/loyalsoldier/geosite.dat.xz" to xz(bundled),
                "geo/loyalsoldier/geosite.dat.codes" to "sha256 abc\nru\ngoogle\n".encodeToByteArray(),
            ),
        )
        val library = GeoLibrary(root, assets::open)

        assertEquals("abc", library.version(loyalsoldier))
        assertEquals(listOf("ru", "google"), library.codes(loyalsoldier))
        assertTrue(assets.opened.none { it.endsWith(".xz") })
    }

    @Test
    fun withoutAListTheBundledCategoriesAreReadOnceAndRemembered() = withRoot { root ->
        val assets = Assets(mapOf("geo/loyalsoldier/geosite.dat.xz" to xz(bundled)))
        GeoLibrary(root, assets::open).codes(loyalsoldier)
        assets.opened.clear()

        val again = GeoLibrary(root, assets::open)

        assertEquals(listOf("ru", "google"), again.codes(loyalsoldier))
        assertEquals(sha256(bundled), again.version(loyalsoldier))
        assertTrue(assets.opened.isEmpty())
    }

    // Categories are skipped over while they are listed: the version must still count every byte.
    @Test
    fun theVersionOfABigBundledFileIsTheChecksumOfAllOfIt() = withRoot { root ->
        val big = geoDat(geoEntry("RU", 300_000), geoEntry("ADS", 900_000), geoEntry("GOOGLE", 5))
        val library = GeoLibrary(root, Assets(mapOf("geo/loyalsoldier/geosite.dat.xz" to xz(big)))::open)

        assertEquals(sha256(big), library.version(loyalsoldier))
    }

    @Test
    fun aDownloadedVersionTakesOverItsLink() = withRoot { root ->
        val library = GeoLibrary(root, Assets(mapOf("geo/loyalsoldier/geosite.dat.xz" to xz(bundled)))::open)

        library.save(ResourceFileLoyalsoldierGeoSiteUrl, ByteArrayInputStream(newer))

        assertEquals(sha256(newer), library.version(loyalsoldier))
        assertEquals(listOf("ru", "google", "new"), library.codes(loyalsoldier))
        assertContentEquals(newer, library.open(loyalsoldier)!!.use { it.readBytes() })
    }

    @Test
    fun aDownloadThatIsTheBundledFileIsNotKeptTwice() = withRoot { root ->
        val library = GeoLibrary(root, Assets(mapOf("geo/loyalsoldier/geosite.dat.xz" to xz(bundled)))::open)
        library.save(ResourceFileLoyalsoldierGeoSiteUrl, ByteArrayInputStream(newer))

        library.save(ResourceFileLoyalsoldierGeoSiteUrl, ByteArrayInputStream(bundled))

        assertEquals(sha256(bundled), library.version(loyalsoldier))
        assertTrue(root.walk().none { it.isFile && it.name.endsWith(".gz") })
    }

    @Test
    fun theNextFetchOfALinkAsksWhetherTheVersionItHasChanged() = withRoot { root ->
        val library = GeoLibrary(root, Assets(mapOf("geo/loyalsoldier/geosite.dat.xz" to xz(bundled)))::open)
        assertNull(library.validatorsOf(ResourceFileLoyalsoldierGeoSiteUrl))

        library.save(ResourceFileLoyalsoldierGeoSiteUrl, ByteArrayInputStream(newer), etag = "\"a\"", lastModified = "Mon")
        assertEquals(ResourceFileValidators("\"a\"", "Mon"), library.validatorsOf(ResourceFileLoyalsoldierGeoSiteUrl))

        // The bundled file serves a download identical to it, and the next fetch asks about that one.
        library.save(ResourceFileLoyalsoldierGeoSiteUrl, ByteArrayInputStream(bundled), etag = "\"b\"", lastModified = null)
        assertEquals(ResourceFileValidators("\"b\"", null), library.validatorsOf(ResourceFileLoyalsoldierGeoSiteUrl))
    }

    @Test
    fun aVersionTheServerCallsCurrentCountsAsFetchedNow() = withRoot { root ->
        val library = GeoLibrary(root, Assets(mapOf("geo/loyalsoldier/geosite.dat.xz" to xz(bundled)))::open)
        library.save(ResourceFileLoyalsoldierGeoSiteUrl, ByteArrayInputStream(newer), etag = "\"a\"")
        val before = library.fetchedAtMillis(loyalsoldier)!!

        Thread.sleep(5)
        assertTrue(library.markNotModified(ResourceFileLoyalsoldierGeoSiteUrl))

        assertTrue(library.fetchedAtMillis(loyalsoldier)!! > before)
        assertEquals(sha256(newer), library.version(loyalsoldier))
        assertEquals(ResourceFileValidators("\"a\"", null), library.validatorsOf(ResourceFileLoyalsoldierGeoSiteUrl))
    }

    @Test
    fun aLinkThatWasNeverFetchedCannotBeCalledCurrent() = withRoot { root ->
        val library = GeoLibrary(root, Assets(mapOf("geo/loyalsoldier/geosite.dat.xz" to xz(bundled)))::open)
        assertFalse(library.markNotModified(ResourceFileLoyalsoldierGeoSiteUrl))
        assertNull(library.fetchedAtMillis(loyalsoldier))
    }

    @Test
    fun aLinkWithNothingBundledIsUnavailableUntilDownloaded() = withRoot { root ->
        val library = GeoLibrary(root, Assets(emptyMap())::open)
        val provider = GeoLibrary.urlSource("https://provider.example/geo.dat")

        assertNull(library.version(provider))
        assertNull(library.codes(provider))

        library.save("https://provider.example/geo.dat", ByteArrayInputStream(newer))

        assertEquals(listOf("ru", "google", "new"), library.codes(provider))
    }

    @Test
    fun theCnPrivateListOfEveryPresetIsTheV2flyOne() {
        assertEquals("geo/v2fly/geoip-only-cn-private.dat", GeoLibrary.bundledAssetOf(ResourceFileV2FlyGeoIpOnlyCnPrivateUrl))
        assertEquals("geo/loyalsoldier/geosite.dat", GeoLibrary.bundledAssetOf(" $ResourceFileLoyalsoldierGeoSiteUrl "))
        assertNull(GeoLibrary.bundledAssetOf("https://provider.example/geo.dat"))
    }

    private fun xz(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out ->
        XZOutputStream(out, LZMA2Options(0)).use { it.write(bytes) }
    }.toByteArray()

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun withRoot(block: (File) -> Unit) {
        val root = Files.createTempDirectory("geo-library").toFile()
        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }
}

class GeoLibraryFetchTimeTest {
    @Test
    fun aFetchCountsEvenWhenNothingChangedOrItWasTheBundledFile() {
        val root = Files.createTempDirectory("geo-fetch").toFile()
        try {
            val bundled = geoDat(geoEntry("RU", 10))
            val xz = ByteArrayOutputStream().also { out -> XZOutputStream(out, LZMA2Options(0)).use { it.write(bundled) } }.toByteArray()
            val library = GeoLibrary(root, { path -> if (path == "geo/loyalsoldier/geosite.dat.xz") ByteArrayInputStream(xz) else null })
            val source = GeoLibrary.urlSource(ResourceFileLoyalsoldierGeoSiteUrl)
            assertNull(library.fetchedAtMillis(source))

            library.save(ResourceFileLoyalsoldierGeoSiteUrl, ByteArrayInputStream(bundled))

            assertTrue((library.fetchedAtMillis(source) ?: 0) > 0)
        } finally {
            root.deleteRecursively()
        }
    }
}

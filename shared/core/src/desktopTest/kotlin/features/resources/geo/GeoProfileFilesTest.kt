// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeoProfileFilesTest {
    private val ru = geoEntry("RU", 300)
    private val google = geoEntry("GOOGLE", 200)
    private val ads = geoEntry("CATEGORY-ADS-ALL", 5_000)

    private class FakeSources : GeoSources {
        val files = mutableMapOf<String, Pair<String, ByteArray>>()
        var opened = 0

        override fun version(source: String) = files[source]?.first
        override fun codes(source: String) = files[source]?.second?.let { GeoDatFile.codes(ByteArrayInputStream(it)) }
        override fun open(source: String): InputStream? = files[source]?.second?.let { opened++; ByteArrayInputStream(it) }
    }

    @Test
    fun theCoreGetsOnlyTheCategoriesTheRulesRead() = withDir { dir ->
        val sources = FakeSources().apply { files["bundled:geosite"] = "v1" to geoDat(ru, google, ads) }
        val profile = GeoProfileFiles(dir, sources)
        profile.bind("geosite.dat", "bundled:geosite")

        val result = profile.materialize(mapOf("geosite.dat" to setOf("google", "ru", "netflix")))

        assertContentEquals(ru + google, File(dir, "geosite.dat").readBytes())
        assertEquals(mapOf("geosite.dat" to setOf("netflix")), result.missing)
        assertEquals(setOf("geosite.dat"), result.rebuilt)
    }

    @Test
    fun nothingIsRebuiltWhenTheSourceAndTheRulesStayTheSame() = withDir { dir ->
        val sources = FakeSources().apply { files["s"] = "v1" to geoDat(ru, google, ads) }
        val profile = GeoProfileFiles(dir, sources)
        profile.bind("geosite.dat", "s")
        profile.materialize(mapOf("geosite.dat" to setOf("ru", "google")))
        sources.opened = 0

        // Fewer categories than the file holds is fine too; a new instance reads what was built.
        val again = GeoProfileFiles(dir, sources).materialize(mapOf("geosite.dat" to setOf("ru")))

        assertEquals(0, sources.opened)
        assertEquals(emptySet(), again.rebuilt)
    }

    @Test
    fun aNewVersionOrANewCategoryRebuildsTheFile() = withDir { dir ->
        val sources = FakeSources().apply { files["s"] = "v1" to geoDat(ru, google, ads) }
        val profile = GeoProfileFiles(dir, sources)
        profile.bind("geosite.dat", "s")
        profile.materialize(mapOf("geosite.dat" to setOf("ru")))

        profile.materialize(mapOf("geosite.dat" to setOf("ru", "category-ads-all")))
        assertContentEquals(ru + ads, File(dir, "geosite.dat").readBytes())

        val ru2 = geoEntry("RU", 301)
        sources.files["s"] = "v2" to geoDat(ru2, google, ads)
        profile.materialize(mapOf("geosite.dat" to setOf("ru", "category-ads-all")))
        assertContentEquals(ru2 + ads, File(dir, "geosite.dat").readBytes())
    }

    @Test
    fun aFileWhoseSourceIsGoneKeepsWhatItHasAndIsReported() = withDir { dir ->
        val sources = FakeSources().apply { files["s"] = "v1" to geoDat(ru, google) }
        val profile = GeoProfileFiles(dir, sources)
        profile.bind("geosite.dat", "s")
        profile.materialize(mapOf("geosite.dat" to setOf("ru")))
        sources.files.clear()

        val result = profile.materialize(mapOf("geosite.dat" to setOf("ru", "google")))

        assertEquals(setOf("geosite.dat"), result.unavailable)
        assertContentEquals(ru, File(dir, "geosite.dat").readBytes())
    }

    @Test
    fun theCategoriesOfABoundFileAreTheSourcesNotTheTrimmedOnes() = withDir { dir ->
        val sources = FakeSources().apply { files["s"] = "v1" to geoDat(ru, google, ads) }
        val profile = GeoProfileFiles(dir, sources)
        profile.bind("geosite.dat", "s")
        profile.materialize(mapOf("geosite.dat" to setOf("ru")))

        assertEquals(listOf("ru", "google", "category-ads-all"), profile.codes("geosite.dat"))
        assertTrue(profile.isAvailable("geosite.dat"))
    }

    @Test
    fun aFileOfTheOldKindIsReadAsItIsUntilItIsBound() = withDir { dir ->
        File(dir, "custom.dat").writeBytes(geoDat(ru, google))
        val profile = GeoProfileFiles(dir, FakeSources())

        assertNull(profile.source("custom.dat"))
        assertEquals(listOf("RU", "GOOGLE"), profile.codes("custom.dat"))
        assertTrue(profile.isAvailable("custom.dat"))
        assertFalse(profile.isAvailable("other.dat"))
        // Unbound files are not touched.
        assertEquals(emptySet(), profile.materialize(mapOf("custom.dat" to setOf("ru"))).rebuilt)
        assertContentEquals(geoDat(ru, google), File(dir, "custom.dat").readBytes())
    }

    @Test
    fun noCategoryNeededMeansNoFile() = withDir { dir ->
        val sources = FakeSources().apply { files["s"] = "v1" to geoDat(ru) }
        val profile = GeoProfileFiles(dir, sources)
        File(dir, "geoip.dat").writeBytes(geoDat(ru, google, ads))
        profile.bind("geoip.dat", "s")

        profile.materialize(mapOf("geoip.dat" to setOf("netflix")))

        assertFalse(File(dir, "geoip.dat").exists())
    }

    private fun withDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("geo-profile").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }
}

class PrepareGeoFilesForCoreTest {
    @Test
    fun theCoreGetsWhatItsConfigReads() {
        val root = Files.createTempDirectory("geo-core").toFile()
        try {
            val site = geoDat(geoEntry("CATEGORY-RU", 10), geoEntry("GOOGLE", 10), geoEntry("ADS", 10))
            val library = GeoLibrary(root, { null })
            library.save("https://p.example/site.dat", ByteArrayInputStream(site))
            val dir = File(root, "profiles/1").apply { mkdirs() }
            library.profile(dir).bind("geosite.dat", GeoLibrary.urlSource("https://p.example/site.dat"))

            val result = prepareGeoFilesForCore(dir, """{"routing":{"rules":[{"domain":["geosite:google"]}]}}""", library)

            assertEquals(setOf("geosite.dat"), result?.rebuilt)
            assertEquals(listOf("google"), GeoDatFile.codes(File(dir, "geosite.dat").inputStream()))
            assertNull(prepareGeoFilesForCore(dir, "{}", library = null))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun aProfileCutAheadOfTimeIsNotCutAgainAtConnect() {
        val root = Files.createTempDirectory("geo-prebuild").toFile()
        try {
            val site = geoDat(geoEntry("CATEGORY-RU", 10), geoEntry("GOOGLE", 10), geoEntry("ADS", 10))
            val library = GeoLibrary(root, { null })
            library.save("https://p.example/site.dat", ByteArrayInputStream(site))
            val dir = File(root, "profiles/1").apply { mkdirs() }
            library.profile(dir).bind("geosite.dat", GeoLibrary.urlSource("https://p.example/site.dat"))

            val ahead = prebuildGeoFiles(dir, """{"rules":[{"domain":["geosite:category-ru"]}]}""", library)

            assertEquals(setOf("geosite.dat"), ahead?.rebuilt)
            val atConnect = prepareGeoFilesForCore(dir, """{"routing":{"rules":[{"domain":["geosite:category-ru"]}]}}""", library)
            assertEquals(emptySet(), atConnect?.rebuilt)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun aNewVersionIsCutAheadOfTimeForWhatTheLastConnectReadToo() {
        val root = Files.createTempDirectory("geo-prebuild").toFile()
        try {
            val library = GeoLibrary(root, { null })
            library.save("https://p.example/site.dat", ByteArrayInputStream(geoDat(geoEntry("CATEGORY-RU", 10), geoEntry("GOOGLE", 10))))
            val dir = File(root, "profiles/1").apply { mkdirs() }
            library.profile(dir).bind("geosite.dat", GeoLibrary.urlSource("https://p.example/site.dat"))
            // The app adds rules of its own at connect: the profile's config does not name google.
            prepareGeoFilesForCore(dir, """{"routing":{"rules":[{"domain":["geosite:category-ru","geosite:google"]}]}}""", library)
            library.save("https://p.example/site.dat", ByteArrayInputStream(geoDat(geoEntry("CATEGORY-RU", 12), geoEntry("GOOGLE", 10), geoEntry("NEW", 1))))

            prebuildGeoFiles(dir, """{"rules":[{"domain":["geosite:category-ru"]}]}""", library)

            assertEquals(listOf("category-ru", "google"), GeoDatFile.codes(File(dir, "geosite.dat").inputStream()))
            val atConnect = prepareGeoFilesForCore(dir, """{"routing":{"rules":[{"domain":["geosite:category-ru","geosite:google"]}]}}""", library)
            assertEquals(emptySet(), atConnect?.rebuilt)
        } finally {
            root.deleteRecursively()
        }
    }
}

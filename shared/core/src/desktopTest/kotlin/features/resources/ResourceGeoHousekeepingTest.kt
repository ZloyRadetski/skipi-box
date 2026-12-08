// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources

import features.resources.geo.GeoLibrary
import features.resources.geo.geoDat
import features.resources.geo.geoEntry
import features.resources.runtime.writeResourceFileAtomically
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ResourceGeoHousekeepingTest {
    private val site = geoDat(geoEntry("CATEGORY-RU", 50_000), geoEntry("GOOGLE", 100))
    private val assets = mapOf(
        "geo/runetfreedom/geosite.dat.xz" to xz(site),
        "geo/runetfreedom/geoip.dat.xz" to xz(geoDat(geoEntry("RU", 100))),
        "geo/loyalsoldier/geosite.dat.xz" to xz(site),
        "geo/loyalsoldier/geoip.dat.xz" to xz(geoDat(geoEntry("CN", 100))),
        "geo/v2fly/geoip-only-cn-private.dat.xz" to xz(geoDat(geoEntry("PRIVATE", 10))),
        "xray/direct-cidr-v4.txt" to "1.0.0.0/8\n".encodeToByteArray(),
        "xray/direct-cidr-v6.txt" to "2001::/16\n".encodeToByteArray(),
    )

    private fun openAsset(path: String): InputStream? = assets[path]?.let(::ByteArrayInputStream)

    @Test
    fun everyLiveProfileLosesItsFullCopiesAndTheirDownloadsAreSharedOnce() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val downloaded = geoDat(geoEntry("CATEGORY-RU", 60_000), geoEntry("GOOGLE", 100), geoEntry("NEW", 1))
        listOf(1, 2).forEach { id ->
            File(root, "profiles/$id").apply { mkdirs() }.let { dir ->
                File(dir, ".resource-source").writeText("3")
                File(dir, "geosite.dat").apply { writeBytes(downloaded); setLastModified(5_000) }
                File(dir, "geoip.dat").apply { writeBytes(geoDat(geoEntry("RU", 100))); setLastModified(500) }
            }
        }

        cleanUpGeoFiles(root, library, live(1 to ResourceFileSourceRunetFreedomGithub, 2 to ResourceFileSourceRunetFreedomGithub), 1_000, ::openAsset, ::write)

        listOf(1, 2).forEach { id ->
            assertFalse(File(root, "profiles/$id/geosite.dat").exists())
            assertFalse(File(root, "profiles/$id/geoip.dat").exists())
            assertEquals(listOf("category-ru", "google", "new"), library.profile(File(root, "profiles/$id")).codes("geosite.dat"))
        }
        assertEquals(1, library.store.keys().size)
    }

    @Test
    fun theFolderOfAProfileThatIsGoneIsDeletedOnceItIsOld() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val gone = File(root, "profiles/9").apply { mkdirs(); File(this, "geosite.dat").writeBytes(site) }
        val fresh = File(root, "profiles/10").apply { mkdirs(); File(this, "geosite.dat").writeBytes(site) }
        gone.walk().forEach { it.setLastModified(1_000) }

        cleanUpGeoFiles(root, library, live(1 to ResourceFileSourceRunetFreedomGithub), 0, ::openAsset, ::write, nowMillis = 1_000 + 2 * DayMillis)

        assertFalse(gone.exists())
        // A folder younger than a day may belong to a profile created this moment.
        assertTrue(fresh.exists())
        assertTrue(File(root, "profiles/1").isDirectory)
    }

    @Test
    fun withoutAnyLiveProfileNothingIsDeleted() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val folder = File(root, "profiles/9").apply { mkdirs(); File(this, "geosite.dat").writeBytes(site) }
        folder.walk().forEach { it.setLastModified(1_000) }

        cleanUpGeoFiles(root, library, emptyList(), 0, ::openAsset, ::write, nowMillis = 1_000 + 2 * DayMillis)

        assertTrue(File(folder, "geosite.dat").exists())
    }

    @Test
    fun theOldSharedCopiesAtTheTopAreDroppedOnceTheyWereHandedToTheProfiles() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        File(root, "geosite.dat").writeBytes(site)
        File(root, "geoip.dat").writeBytes(site)
        File(root, "xray").writeText("core")
        File(root, "custom.dat").writeText("custom")
        File(root, ".profile-resources-migrated-v1").writeText("done")

        cleanUpGeoFiles(root, library, live(1 to ResourceFileSourceRunetFreedomGithub), 0, ::openAsset, ::write)

        assertFalse(File(root, "geosite.dat").exists())
        assertFalse(File(root, "geoip.dat").exists())
        assertTrue(File(root, "xray").exists())
        assertTrue(File(root, "custom.dat").exists())
    }

    @Test
    fun aDownloadNoProfileReadsAnyMoreIsRemoved() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        library.save("https://provider.example/old.dat", ByteArrayInputStream(site))
        File(root, "geo/store/geo-url-x.123.gz.tmp").writeText("partial")

        cleanUpGeoFiles(root, library, live(1 to ResourceFileSourceRunetFreedomGithub), 0, ::openAsset, ::write, nowMillis = System.currentTimeMillis() + 2 * 60 * 60 * 1000)

        assertTrue(library.store.keys().isEmpty())
        assertFalse(File(root, "geo/store/geo-url-x.123.gz.tmp").exists())
    }

    private fun live(vararg profiles: Pair<Int, Int>) = profiles.map { (id, source) -> ResourceFileScope(id, source) }

    private fun write(target: File, block: (java.io.OutputStream) -> Unit) = writeResourceFileAtomically(target, write = block)

    private fun xz(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out ->
        XZOutputStream(out, LZMA2Options(0)).use { it.write(bytes) }
    }.toByteArray()

    private fun withRoot(block: (File) -> Unit) {
        val root = Files.createTempDirectory("geo-housekeeping").toFile()
        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }

    private companion object {
        const val DayMillis = 24L * 60 * 60 * 1000
    }
}

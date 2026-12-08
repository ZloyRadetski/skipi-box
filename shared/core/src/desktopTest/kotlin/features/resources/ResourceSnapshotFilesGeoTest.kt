// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources

import features.resources.geo.GeoLibrary
import features.resources.geo.GeoSourceStore
import features.resources.geo.geoDat
import features.resources.geo.geoEntry
import features.resources.runtime.writeResourceFileAtomically
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import features.resources.runtime.ResourceFileValidators
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A profile's geo files with the shared geo library: bound to their sources, never copied in full. */
class ResourceSnapshotFilesGeoTest {
    private val runetSite = geoDat(geoEntry("CATEGORY-RU", 500), geoEntry("RU-BLOCKED", 4_000))
    private val loyalSite = geoDat(geoEntry("GOOGLE", 300))
    private val downloaded = geoDat(geoEntry("CATEGORY-RU", 510), geoEntry("RU-BLOCKED", 4_000), geoEntry("NEW", 3))

    private val assets = mapOf(
        "geo/runetfreedom/geosite.dat.xz" to xz(runetSite),
        "geo/runetfreedom/geoip.dat.xz" to xz(geoDat(geoEntry("RU", 100))),
        "geo/loyalsoldier/geosite.dat.xz" to xz(loyalSite),
        "geo/loyalsoldier/geoip.dat.xz" to xz(geoDat(geoEntry("CN", 100))),
        "geo/v2fly/geoip-only-cn-private.dat.xz" to xz(geoDat(geoEntry("PRIVATE", 10))),
        "xray/direct-cidr-v4.txt" to "1.0.0.0/8\n".encodeToByteArray(),
        "xray/direct-cidr-v6.txt" to "2001::/16\n".encodeToByteArray(),
    )

    private fun openAsset(path: String): InputStream? = assets[path]?.let(::ByteArrayInputStream)

    @Test
    fun aProfileGetsItsSourceBoundAndNoFullCopy() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val snapshot = snapshot(root, library, id = 3, source = ResourceFileSourceRunetFreedomGithub)

        snapshot.ensure()

        val profile = library.profile(snapshot.dataDir)
        assertEquals(GeoLibrary.urlSource(ResourceFileRunetFreedomGeoSiteUrl), profile.source(ResourceFileGeoSiteName))
        assertEquals(GeoLibrary.urlSource(ResourceFileRunetFreedomGeoIpUrl), profile.source(ResourceFileGeoIpName))
        assertFalse(snapshot.file(ResourceFileKind.GeoSite).exists())
        assertEquals(listOf("category-ru", "ru-blocked"), profile.codes(ResourceFileGeoSiteName))
        // The small text lists are still copied as they are.
        assertTrue(snapshot.file(ResourceFileKind.DirectCidrIpv4).isFile)
        assertEquals("3", File(snapshot.dataDir, ".resource-source").readText())
    }

    @Test
    fun aFileThisSourceDownloadedBeforeMovesIntoTheSharedStore() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val snapshot = snapshot(root, library, id = 3, source = ResourceFileSourceRunetFreedomGithub)
        snapshot.markResourceFileSource(ResourceFileSourceRunetFreedomGithub)
        snapshot.file(ResourceFileKind.GeoSite).apply { parentFile.mkdirs(); writeBytes(downloaded); setLastModified(5_000) }

        snapshot.ensure(bundledUpdatedAtMillis = 1_000)

        assertFalse(snapshot.file(ResourceFileKind.GeoSite).exists())
        assertEquals(listOf("category-ru", "ru-blocked", "new"), library.codes(GeoLibrary.urlSource(ResourceFileRunetFreedomGeoSiteUrl)))
    }

    @Test
    fun aBundledCopyOfTheOldKindIsJustDropped() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val snapshot = snapshot(root, library, id = 3, source = ResourceFileSourceRunetFreedomGithub)
        snapshot.markResourceFileSource(ResourceFileSourceRunetFreedomGithub)
        snapshot.file(ResourceFileKind.GeoSite).apply { parentFile.mkdirs(); writeBytes(runetSite); setLastModified(500) }

        snapshot.ensure(bundledUpdatedAtMillis = 1_000)

        assertFalse(snapshot.file(ResourceFileKind.GeoSite).exists())
        assertTrue(library.store.keys().isEmpty())
    }

    @Test
    fun anotherSourceRebindsTheProfileAndItsOldFileIsNotKeptForTheNewLink() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        snapshot(root, library, id = 3, source = ResourceFileSourceLoyalsoldierGithub).apply {
            ensure()
            file(ResourceFileKind.GeoSite).apply { parentFile.mkdirs(); writeBytes(loyalSite); setLastModified(5_000) }
        }

        val switched = snapshot(root, library, id = 3, source = ResourceFileSourceRunetFreedomGithub)
        switched.ensure(bundledUpdatedAtMillis = 1_000)

        assertEquals(GeoLibrary.urlSource(ResourceFileRunetFreedomGeoSiteUrl), library.profile(switched.dataDir).source(ResourceFileGeoSiteName))
        assertFalse(switched.file(ResourceFileKind.GeoSite).exists())
        assertTrue(library.store.keys().isEmpty())
    }

    @Test
    fun aPickedFileStaysUntilTheSourceChanges() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val snapshot = snapshot(root, library, id = 3, source = ResourceFileSourceRunetFreedomGithub)
        snapshot.ensure()

        snapshot.replace(ResourceFileKind.GeoSite) { ByteArrayInputStream(downloaded) }
        snapshot.ensure()

        val profile = library.profile(snapshot.dataDir)
        assertTrue(profile.source(ResourceFileGeoSiteName)!!.startsWith("store:"))
        assertEquals(listOf("category-ru", "ru-blocked", "new"), profile.codes(ResourceFileGeoSiteName))
        assertFalse(snapshot.file(ResourceFileKind.GeoSite).exists())
    }

    @Test
    fun aFinishedDownloadMovesIntoTheStoreUnderItsLink() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val snapshot = snapshot(root, library, id = 3, source = ResourceFileSourceRunetFreedomGithub)
        snapshot.ensure()
        snapshot.file(ResourceFileKind.GeoSite).writeBytes(downloaded)

        val adopted = snapshot.adoptDownloaded(ResourceFileUpdateDownload.BuiltIn(ResourceFileKind.GeoSite, ResourceFileRunetFreedomGeoSiteUrl))

        assertTrue(adopted)
        assertFalse(snapshot.file(ResourceFileKind.GeoSite).exists())
        assertNotNull(library.store.get(GeoSourceStore.keyOfUrl(ResourceFileRunetFreedomGeoSiteUrl)))
        assertEquals(listOf("category-ru", "ru-blocked", "new"), library.profile(snapshot.dataDir).codes(ResourceFileGeoSiteName))
    }

    @Test
    fun aGeoUpdateAsksWhetherTheFileChangedAndAnUnchangedOneOnlyCountsAsFetched() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val snapshot = snapshot(root, library, id = 3, source = ResourceFileSourceRunetFreedomGithub)
        snapshot.ensure()
        val download = ResourceFileUpdateDownload.BuiltIn(ResourceFileKind.GeoSite, ResourceFileRunetFreedomGeoSiteUrl)
        assertNull(snapshot.geoValidators(download))
        snapshot.file(ResourceFileKind.GeoSite).writeBytes(downloaded)
        assertTrue(snapshot.adoptDownloaded(download, ResourceFileValidators(etag = "\"v1\"")))

        assertEquals(ResourceFileValidators(etag = "\"v1\""), snapshot.geoValidators(download))
        val fetched = library.fetchedAtMillis(GeoLibrary.urlSource(ResourceFileRunetFreedomGeoSiteUrl))!!
        Thread.sleep(5)
        assertTrue(snapshot.keepNotModified(download))

        assertTrue(library.fetchedAtMillis(GeoLibrary.urlSource(ResourceFileRunetFreedomGeoSiteUrl))!! > fetched)
        assertEquals(listOf("category-ru", "ru-blocked", "new"), library.profile(snapshot.dataDir).codes(ResourceFileGeoSiteName))
        // Text files and custom ones are always fetched whole.
        assertNull(snapshot.geoValidators(ResourceFileUpdateDownload.BuiltIn(ResourceFileKind.DirectCidrIpv4, "https://x.example/v4.txt")))
    }

    @Test
    fun aDownloadThatIsNoGeoFileIsLeftAloneAndTheSourceStillServes() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val snapshot = snapshot(root, library, id = 3, source = ResourceFileSourceRunetFreedomGithub)
        snapshot.ensure()
        snapshot.file(ResourceFileKind.GeoSite).writeText("<html>429</html>")

        assertFalse(snapshot.adoptDownloaded(ResourceFileUpdateDownload.BuiltIn(ResourceFileKind.GeoSite, ResourceFileRunetFreedomGeoSiteUrl)))
        assertEquals(listOf("category-ru", "ru-blocked"), library.profile(snapshot.dataDir).codes(ResourceFileGeoSiteName))
    }

    @Test
    fun restoringTheBundledFileForgetsTheDownloadedOne() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val snapshot = snapshot(root, library, id = 3, source = ResourceFileSourceRunetFreedomGithub)
        snapshot.ensure()
        library.save(ResourceFileRunetFreedomGeoSiteUrl, ByteArrayInputStream(downloaded))

        snapshot.restoreBundled(ResourceFileKind.GeoSite, ResourceFileSourceRunetFreedomGithub, ::openAsset)

        assertNull(library.store.get(GeoSourceStore.keyOfUrl(ResourceFileRunetFreedomGeoSiteUrl)))
        assertEquals(listOf("category-ru", "ru-blocked"), library.profile(snapshot.dataDir).codes(ResourceFileGeoSiteName))
        assertFalse(snapshot.file(ResourceFileKind.GeoSite).exists())
    }

    @Test
    fun theStatusOfABoundFileIsItsSources() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val snapshot = snapshot(root, library, id = 3, source = ResourceFileSourceRunetFreedomGithub)
        snapshot.ensure()

        assertTrue(snapshot.currentStatus().geoSite.exists)

        library.save(ResourceFileRunetFreedomGeoSiteUrl, ByteArrayInputStream(downloaded))
        val status = snapshot.currentStatus().geoSite
        assertEquals(downloaded.size.toLong(), status.sizeBytes)
        assertTrue(status.updatedAtMillis > 0)
    }

    // A provider's own links: one the app bundles works at once, another waits for its download.
    @Test
    fun aCustomSourceIsBoundToItsOwnLinks() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        val provider = "https://provider.example/geosite.dat"
        val scope = ResourceFileScope(
            trafficConfigId = 4,
            resourceFileSource = ResourceFileSourceCustom,
            geoUrls = mapOf(
                ResourceFileGeoSiteName to provider,
                ResourceFileGeoIpName to ResourceFileRunetFreedomGeoIpUrl,
                ResourceFileGeoIpOnlyCnPrivateName to ResourceFileV2FlyGeoIpOnlyCnPrivateUrl,
            ),
        )
        val snapshot = ResourceSnapshotFiles(root, scope, ::writeAtomically, library)
        scopeSource = ResourceFileSourceCustom

        snapshot.ensure()

        val profile = library.profile(snapshot.dataDir)
        assertEquals(GeoLibrary.urlSource(provider), profile.source(ResourceFileGeoSiteName))
        assertTrue(profile.isAvailable(ResourceFileGeoIpName))
        assertFalse(profile.isAvailable(ResourceFileGeoSiteName))
        assertEquals(listOf(provider), library.missingUrls(snapshot.dataDir))
    }

    @Test
    fun aChangedCustomLinkRebindsButAPickedFileStays() = withRoot { root ->
        val library = GeoLibrary(root, ::openAsset)
        fun scope(site: String) = ResourceFileScope(4, ResourceFileSourceCustom, geoUrls = mapOf(ResourceFileGeoSiteName to site, ResourceFileGeoIpName to "https://p.example/ip.dat", ResourceFileGeoIpOnlyCnPrivateName to ResourceFileV2FlyGeoIpOnlyCnPrivateUrl))
        scopeSource = ResourceFileSourceCustom
        ResourceSnapshotFiles(root, scope("https://p.example/a.dat"), ::writeAtomically, library).ensure()
        val edited = ResourceSnapshotFiles(root, scope("https://p.example/b.dat"), ::writeAtomically, library)

        edited.ensure()
        assertEquals(GeoLibrary.urlSource("https://p.example/b.dat"), library.profile(edited.dataDir).source(ResourceFileGeoSiteName))

        edited.replace(ResourceFileKind.GeoIp) { ByteArrayInputStream(downloaded) }
        ResourceSnapshotFiles(root, scope("https://p.example/c.dat"), ::writeAtomically, library).ensure()
        assertTrue(library.profile(edited.dataDir).source(ResourceFileGeoIpName)!!.startsWith("store:"))
    }

    @Test
    fun withoutTheLibraryEverythingWorksAsBefore() = withRoot { root ->
        val snapshot = ResourceSnapshotFiles(root, ResourceFileScope(3, ResourceFileSourceRunetFreedomGithub), ::writeAtomically)
        snapshot.ensureBundledFiles(ResourceFileSourceRunetFreedomGithub, 0L, false, ::openAsset) { _, error -> throw error }
        assertContentEquals(runetSite, snapshot.file(ResourceFileKind.GeoSite).readBytes())
    }

    private fun ResourceSnapshotFiles.ensure(bundledUpdatedAtMillis: Long = 0L) = ensureBundledFiles(
        resourceFileSource = scopeSource,
        bundledUpdatedAtMillis = bundledUpdatedAtMillis,
        restoreAfterPackageUpdate = false,
        openAsset = ::openAsset,
        onRestoreFailure = { _, error -> throw error },
    )

    private var scopeSource = 0

    private fun snapshot(root: File, library: GeoLibrary, id: Int, source: Int): ResourceSnapshotFiles {
        scopeSource = source
        return ResourceSnapshotFiles(root, ResourceFileScope(id, source), ::writeAtomically, library)
    }

    private fun writeAtomically(target: File, write: (java.io.OutputStream) -> Unit) = writeResourceFileAtomically(target, write = write)

    private fun xz(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out ->
        XZOutputStream(out, LZMA2Options(0)).use { it.write(bytes) }
    }.toByteArray()

    private fun withRoot(block: (File) -> Unit) {
        val root = Files.createTempDirectory("snapshot-geo").toFile()
        try {
            block(root)
        } finally {
            root.deleteRecursively()
        }
    }
}

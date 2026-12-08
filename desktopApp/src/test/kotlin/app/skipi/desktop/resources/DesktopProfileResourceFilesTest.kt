// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.config.TrafficConfigResourceSettings
import features.config.TrafficConfigState
import features.resources.ResourceFileKind
import features.resources.ResourceFileSourceRoscomvpnGithub
import java.nio.file.Files
import java.util.Comparator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopProfileResourceFilesTest {

    @Test
    fun theLastGeoFetchIsTheOlderOfTheTwoGeoFilesAndUnknownWhenOneIsMissing() = withXrayRoot { root ->
        val files = DesktopProfileResourceFiles(xrayRootDir = root)
        val profile = profile(id = 5)
        val snapshot = files.snapshot(profile)
        val geoIp = snapshot.file(ResourceFileKind.GeoIp).apply {
            parentFile.mkdirs()
            writeText("ip")
        }
        val geoSite = snapshot.file(ResourceFileKind.GeoSite).apply { writeText("site") }
        assertTrue(geoIp.setLastModified(1_700_000_000_000L))
        assertTrue(geoSite.setLastModified(1_700_000_500_000L))

        assertEquals(1_700_000_000_000L, files.lastGeoFetchAtMillis(profile))

        assertTrue(geoSite.delete())
        assertEquals(0L, files.lastGeoFetchAtMillis(profile))
    }

    @Test
    fun leftoversOfInterruptedDownloadsAreDeletedAndTheRealFilesStay() = withXrayRoot { root ->
        val files = DesktopProfileResourceFiles(xrayRootDir = root)
        val profileDir = root.resolve("profiles/2").apply { mkdirs() }
        val kept = profileDir.resolve("geosite.dat").apply { writeText("site") }
        val leftovers = listOf(
            profileDir.resolve("geosite.dat.11022169251493256198.tmp"),
            profileDir.resolve("geoip.dat.3744.tmp"),
            root.resolve("profiles/3").apply { mkdirs() }.resolve("custom.dat.7.tmp"),
        ).onEach { it.writeText("partial") }

        assertEquals(3, files.deleteInterruptedDownloads())

        assertTrue(kept.exists())
        assertTrue(leftovers.none { it.exists() })
    }

    @Test
    fun aPickedGeoFileIsTheSourceOfItsOwnProfileOnly() = withXrayRoot { root ->
        val files = DesktopProfileResourceFiles(xrayRootDir = root)
        val requested = profile(id = 7, source = ResourceFileSourceRoscomvpnGithub)
        val other = profile(id = 12, source = ResourceFileSourceRoscomvpnGithub)
        val requestedSnapshot = files.snapshot(requested)
        val otherSnapshot = files.snapshot(other)

        requestedSnapshot.replace(ResourceFileKind.GeoIp) { testGeoDat("REQUESTED").inputStream() }

        assertEquals(root.resolve("profiles/7/geoip.dat"), requestedSnapshot.file(ResourceFileKind.GeoIp))
        assertEquals(root.resolve("profiles/12/geoip.dat"), otherSnapshot.file(ResourceFileKind.GeoIp))
        assertEquals(listOf("requested"), files.geoLibrary().profile(requestedSnapshot.dataDir).codes("geoip.dat"))
        assertEquals(emptyList(), files.geoLibrary().profile(otherSnapshot.dataDir).codes("geoip.dat"))
    }

    @Test
    fun aPickedFileThatIsNoGeoFileOrEmptyIsRefusedAndThePreviousOneStays() = withXrayRoot { root ->
        val files = DesktopProfileResourceFiles(xrayRootDir = root)
        val snapshot = files.snapshot(profile(id = 3))

        snapshot.replace(ResourceFileKind.GeoSite) { testGeoDat("AFTER").inputStream() }
        val junkError = runCatching { snapshot.replace(ResourceFileKind.GeoSite) { "after".encodeToByteArray().inputStream() } }.exceptionOrNull()
        val emptyError = runCatching { snapshot.replace(ResourceFileKind.GeoSite) { byteArrayOf().inputStream() } }.exceptionOrNull()

        assertTrue(junkError is IllegalStateException)
        assertTrue(emptyError is IllegalStateException)
        assertEquals(listOf("after"), files.geoLibrary().profile(snapshot.dataDir).codes("geosite.dat"))
    }

    @Test
    fun desktopSnapshotReportsItsProfileStatusAndLeavesGlobalCorePathAtXrayRoot() = withXrayRoot { root ->
        val snapshot = DesktopProfileResourceFiles(xrayRootDir = root).snapshot(profile(id = 19))
        val target = snapshot.file(ResourceFileKind.DirectCidrIpv4).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2))
        }

        val status = snapshot.currentStatus()

        assertTrue(status.directCidrIpv4.exists)
        assertEquals(target.length(), status.directCidrIpv4.sizeBytes)
        assertEquals(target.lastModified(), status.directCidrIpv4.updatedAtMillis)
        assertEquals(root.resolve("xray"), snapshot.file(ResourceFileKind.XrayCore))
    }

    private fun profile(id: Int, source: Int = ResourceFileSourceRoscomvpnGithub) = TrafficConfigState(
        id = id,
        name = "Profile $id",
        rawConfig = "",
        resourceSettings = TrafficConfigResourceSettings(source = source),
    )

    private inline fun withXrayRoot(block: (java.io.File) -> Unit) {
        val root = Files.createTempDirectory("skipi-desktop-resource-snapshot-").toFile()
        try {
            block(root)
        } finally {
            Files.walk(root.toPath()).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
            }
        }
    }
}

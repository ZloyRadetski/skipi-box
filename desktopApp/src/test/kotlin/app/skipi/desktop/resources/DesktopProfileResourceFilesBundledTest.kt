// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.config.TrafficConfigResourceSettings
import features.config.TrafficConfigState
import features.resources.ResourceFileKind
import features.resources.ResourceFileSourceV2FlyGithub
import java.io.File
import java.nio.file.Files
import java.util.Comparator
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopProfileResourceFilesBundledTest {

    // Geo files are bound to the profile's source and read from the bundled ones, not copied in: the core gets them
    // cut to its rules when it starts. The small text lists are still copied.
    @Test
    fun prepareBindsTheProfileToItsBundledSourceFromDesktopClasspathAssets() = withXrayRoot { root ->
        val profile = profile(id = 31)
        val files = DesktopProfileResourceFiles(xrayRootDir = root)

        val prepared = files.prepare(
            profile = profile,
            bundledUpdatedAtMillis = 1_000L,
            restoreAfterPackageUpdate = false,
        )

        assertEquals(File(root, "profiles/31"), prepared.dataDir)
        val status = prepared.currentStatus()
        listOf(status.geoIp, status.geoSite, status.geoIpOnlyCnPrivate).forEach { assertTrue(it.exists) }
        geoKinds.forEach { kind -> assertFalse(prepared.file(kind).exists(), "${kind.fileName} is not copied whole") }
        textKinds.forEach { kind -> assertTrue(prepared.file(kind).length() > 0L, "${kind.fileName} should be restored") }
        assertTrue(files.geoLibrary().profile(prepared.dataDir).codes(ResourceFileKind.GeoSite.fileName).isNotEmpty())
        assertEquals(ResourceFileSourceV2FlyGithub.toString(), File(prepared.dataDir, ".resource-source").readText())
    }

    @Test
    fun aGeoFileDownloadedAfterThePackageMovesIntoTheSharedLibraryAndTextFilesStay() = withXrayRoot { root ->
        val profile = profile(id = 32)
        val files = DesktopProfileResourceFiles(xrayRootDir = root)
        val existing = files.snapshot(profile)
        existing.markResourceFileSource(ResourceFileSourceV2FlyGithub)
        existing.file(ResourceFileKind.GeoSite).apply {
            parentFile.mkdirs()
            writeBytes(testGeoDat("USER-SITE"))
            setLastModified(2_000L)
        }
        textKinds.forEach { kind ->
            existing.file(kind).apply {
                writeText("user:${kind.fileName}")
                setLastModified(2_000L)
            }
        }

        val prepared = files.prepare(
            profile = profile,
            bundledUpdatedAtMillis = 1_000L,
            restoreAfterPackageUpdate = true,
        )

        assertEquals(listOf("user-site"), files.geoLibrary().profile(prepared.dataDir).codes(ResourceFileKind.GeoSite.fileName))
        assertFalse(prepared.file(ResourceFileKind.GeoSite).exists())
        textKinds.forEach { kind ->
            assertContentEquals(
                "user:${kind.fileName}".encodeToByteArray(),
                prepared.file(kind).readBytes(),
                "A target newer than the explicit bundled timestamp should remain untouched",
            )
        }
    }

    private fun profile(id: Int) = TrafficConfigState(
        id = id,
        name = "Profile $id",
        rawConfig = "",
        resourceSettings = TrafficConfigResourceSettings(source = ResourceFileSourceV2FlyGithub),
    )

    private inline fun withXrayRoot(block: (File) -> Unit) {
        val root = Files.createTempDirectory("skipi-desktop-bundled-snapshot-").toFile()
        try {
            block(root)
        } finally {
            Files.walk(root.toPath()).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
            }
        }
    }

    private companion object {
        val geoKinds = listOf(ResourceFileKind.GeoIp, ResourceFileKind.GeoSite, ResourceFileKind.GeoIpOnlyCnPrivate)
        val textKinds = listOf(ResourceFileKind.DirectCidrIpv4, ResourceFileKind.DirectCidrIpv6)
    }
}

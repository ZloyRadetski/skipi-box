// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

class ResourceStorageMeasureTest {
    @Test
    fun everyByteUnderTheFolderIsCountedOnceInItsPart() {
        val root = Files.createTempDirectory("resource-storage").toFile()
        try {
            File(root, "profiles/1").mkdirs()
            File(root, "profiles/1/geosite.dat").writeBytes(ByteArray(100))
            File(root, "profiles/1/custom.txt").writeBytes(ByteArray(5))
            File(root, "profiles/2").mkdirs()
            File(root, "profiles/2/geoip.dat").writeBytes(ByteArray(30))
            File(root, "geo/store").mkdirs()
            File(root, "geo/store/url-a-0123.dat.gz").writeBytes(ByteArray(1_000))
            File(root, "geo/bundled").mkdirs()
            File(root, "geo/bundled/x.codes").writeBytes(ByteArray(7))
            File(root, "geosite.dat").writeBytes(ByteArray(50))

            val usage = measureResourceStorage(root, File(root, "profiles/1"))

            assertEquals(ResourceStorageUsage(profileBytes = 105, otherProfilesBytes = 30, sharedGeoBytes = 1_000, otherBytes = 57), usage)
            assertEquals(1_192, usage.totalBytes)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun aFolderThatIsNotThereTakesNothing() {
        val root = Files.createTempDirectory("resource-storage").toFile()
        try {
            assertEquals(ResourceStorageUsage(0, 0, 0, 0), measureResourceStorage(root, File(root, "profiles/9")))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun theAppsBiggestFoldersAreNamedByTheirPath() {
        val root = Files.createTempDirectory("app-data").toFile()
        try {
            File(root, "files/updates").mkdirs()
            File(root, "files/updates/v1.apk").writeBytes(ByteArray(500))
            File(root, "files/xray/profiles/3").mkdirs()
            File(root, "files/xray/profiles/3/geosite.dat").writeBytes(ByteArray(200))
            File(root, "files/xray/geo/store").mkdirs()
            File(root, "files/xray/geo/store/a.gz").writeBytes(ByteArray(100))
            File(root, "databases").mkdirs()
            File(root, "databases/app.db").writeBytes(ByteArray(50))
            File(root, "top.txt").writeBytes(ByteArray(1))

            val (total, folders) = measureAppFolders(root)

            assertEquals(851, total)
            assertEquals(
                listOf(
                    features.resources.StorageFolder("files/updates", 500),
                    features.resources.StorageFolder("files/xray/profiles", 200),
                    features.resources.StorageFolder("files/xray/geo", 100),
                    features.resources.StorageFolder("databases", 50),
                ),
                folders,
            )
        } finally {
            root.deleteRecursively()
        }
    }
}


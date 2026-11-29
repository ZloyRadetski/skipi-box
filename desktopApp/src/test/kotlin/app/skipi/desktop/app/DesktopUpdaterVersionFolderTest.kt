// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.updater.AppUpdateChannel
import features.updater.AppUpdateInfo
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** REQ-14: a version name from the release manifest never points the download outside its own folder. */
class DesktopUpdaterVersionFolderTest {
    private val root: Path = Files.createTempDirectory("skipi-updater-folder-")
    private val updates: Path = root.resolve("updates")

    @AfterTest
    fun cleanup() {
        root.toFile().deleteRecursively()
    }

    @Test
    fun aVersionNamedTwoDotsStaysInsideTheUpdatesFolder() = assertDownloadStaysInside("..")

    @Test
    fun aVersionNamedOneDotDoesNotDownloadIntoTheUpdatesFolderItself() = assertDownloadStaysInside(".")

    private fun assertDownloadStaysInside(version: String) = runBlocking<Unit> {
        val folders = CopyOnWriteArrayList<Path>()
        val offer = AppUpdateInfo(
            versionName = version, versionCode = 600, releaseTitle = "t", changelog = "",
            downloadUrl = "https://github.com/dl/SKIPI-windows-x64.msi",
            assetName = "SKIPI-windows-x64.msi", apkSizeBytes = 1000, publishedAt = "",
        )
        val updater = DesktopAppUpdater(
            scope = CoroutineScope(Dispatchers.Unconfined),
            updatesRoot = updates,
            checkRelease = { _: AppUpdateChannel, _ -> DesktopAppUpdateCheck.Available(offer) },
            downloadFile = { _, folder, _ ->
                folders.add(folder)
                Result.failure(java.io.IOException("not downloaded in this test"))
            },
        )
        updater.check(AppUpdateChannel.Stable)

        updater.download()?.join()

        folders.forEach { folder ->
            assertTrue(
                folder.toAbsolutePath().normalize().parent == updates.toAbsolutePath().normalize(),
                "version '$version' downloads into $folder, which is not a folder under $updates",
            )
        }
    }
}

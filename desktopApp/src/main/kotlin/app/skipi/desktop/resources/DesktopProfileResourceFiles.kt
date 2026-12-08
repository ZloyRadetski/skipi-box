// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.config.TrafficConfigState
import features.resources.ResourceFileKind
import features.resources.ResourceFileScope
import features.resources.ResourceSnapshotFiles
import features.resources.geo.GeoLibrary
import features.resources.geo.GeoRuntime
import features.resources.runtime.writeResourceFileAtomically
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import features.resources.resourceFileScope

private val InterruptedDownloadName = Regex(""".+\.\d+\.tmp""")

internal class DesktopProfileResourceFiles(
    private val xrayRootDir: File = DesktopSettingsLibraries.defaultPath().parent
        ?.resolve("xray")
        ?.toFile()
        ?: error("Desktop settings path must have a parent"),
) {
    fun snapshot(profile: TrafficConfigState): ResourceSnapshotFiles {
        return snapshot(
            profile.resourceFileScope(),
        )
    }

    fun snapshot(scope: ResourceFileScope): ResourceSnapshotFiles {
        return ResourceSnapshotFiles(
            xrayRootDir = xrayRootDir,
            scope = scope,
            atomicWrite = ::writeAtomically,
            geoLibrary = geoLibrary(),
        )
    }

    /**
     * The app's geo library: full geo files shared by every profile (downloads gzip-compressed under `xray/geo`, the
     * bundled ones read from the app's resources), installed on first use.
     */
    fun geoLibrary(): GeoLibrary = GeoRuntime.install(xrayRootDir) {
        GeoLibrary(xrayRootDir, ::openBundledAsset, bundleStamp = { app.ProjectInfo.VERSION_CODE.toString() })
    }

    /** What the routing files take, with [scope]'s profile as the one on screen. */
    fun storageUsage(scope: ResourceFileScope): features.resources.ResourceStorageUsage =
        features.resources.measureResourceStorage(xrayRootDir, snapshot(scope).dataDir)

    fun createDownloader(): DesktopResourceFileDownloader = DesktopResourceFileDownloader(::writeAtomically)

    /**
     * When the profile's geo files were last written, as the older of the two, or 0 when one of them is missing.
     * The automatic update anchors its interval here, so a start does not fetch files that are fresh.
     */
    fun lastGeoFetchAtMillis(profile: TrafficConfigState): Long {
        // A file served by the bundled copy was never fetched (0): the first start after it fetches the fresh one.
        val status = snapshot(profile).currentStatus()
        return minOf(status.geoIp.updatedAtMillis, status.geoSite.updatedAtMillis)
    }

    /**
     * Deletes the temporary files of downloads that never finished (a killed process, an exit mid-download): they
     * are written next to their target as `<name>.<number>.tmp` and were left behind, 67 MB at a time. Returns how
     * many were deleted. Call it before any download of this run starts.
     */
    fun deleteInterruptedDownloads(): Int {
        val folders = listOf(xrayRootDir) + (xrayRootDir.resolve("profiles").listFiles { file -> file.isDirectory }.orEmpty())
        return folders.sumOf { folder ->
            folder.listFiles { file -> file.isFile && InterruptedDownloadName.matches(file.name) }.orEmpty().count { it.delete() }
        }
    }

    fun restoreBundled(scope: ResourceFileScope, kind: ResourceFileKind) {
        snapshot(scope).restoreBundled(
            kind = kind,
            resourceFileSource = scope.resourceFileSource,
            openAsset = ::openBundledAsset,
        )
    }

    fun prepare(
        profile: TrafficConfigState,
        bundledUpdatedAtMillis: Long,
        restoreAfterPackageUpdate: Boolean = false,
    ): ResourceSnapshotFiles = prepare(
        scope = profile.resourceFileScope(),
        bundledUpdatedAtMillis = bundledUpdatedAtMillis,
        restoreAfterPackageUpdate = restoreAfterPackageUpdate,
    )

    fun prepare(
        scope: ResourceFileScope,
        bundledUpdatedAtMillis: Long,
        restoreAfterPackageUpdate: Boolean = false,
    ): ResourceSnapshotFiles {
        val snapshot = snapshot(scope)
        snapshot.dataDir.mkdirs()
        snapshot.migrateLegacyFilesIfNeeded(scope.resourceFileSource)
        snapshot.ensureBundledFiles(
            resourceFileSource = scope.resourceFileSource,
            bundledUpdatedAtMillis = bundledUpdatedAtMillis,
            restoreAfterPackageUpdate = restoreAfterPackageUpdate,
            openAsset = ::openBundledAsset,
            onRestoreFailure = { kind, error ->
                DesktopLogger.warn(
                    "ResourceFiles",
                    "Failed to restore bundled resource file: ${kind.fileName}",
                    error,
                )
            },
        )
        return snapshot
    }

    fun cleanUpGeoFiles(liveProfiles: List<ResourceFileScope>, bundledUpdatedAtMillis: Long) {
        features.resources.cleanUpGeoFiles(
            xrayRootDir = xrayRootDir,
            library = geoLibrary(),
            liveProfiles = liveProfiles,
            bundledUpdatedAtMillis = bundledUpdatedAtMillis,
            openAsset = ::openBundledAsset,
            atomicWrite = ::writeAtomically,
            onFailure = { what, error -> DesktopLogger.warn("ResourceFiles", "Geo clean-up failed for $what", error) },
        )
    }

    private fun openBundledAsset(path: String): InputStream? {
        return DesktopProfileResourceFiles::class.java.classLoader?.getResourceAsStream(path)
    }

    private fun writeAtomically(target: File, write: (OutputStream) -> Unit) {
        writeResourceFileAtomically(target, write = write)
    }
}

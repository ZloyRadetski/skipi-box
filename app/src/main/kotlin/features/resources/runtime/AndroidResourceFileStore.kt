// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.runtime

import features.resources.runtime.ResourceFileValidators
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.system.Os
import features.config.TrafficConfigCustomResourceFile
import features.resources.ResourceFilesStatus
import features.resources.ResourceFileKind
import features.resources.ResourceFileSourceLoyalsoldierGithub
import features.resources.ResourceFileUpdateDownload
import features.resources.ResourceSnapshotFiles
import features.resources.geo.GeoLibrary
import features.resources.geo.GeoRuntime
import java.io.File
import java.io.FileNotFoundException

internal class AndroidResourceFileStore(
    context: Context,
    private val scope: XrayResourceFileScope? = null,
) {
    private val appContext = context.applicationContext
    private val legacyDataDir: File = appContext.xrayResourceFilesDir()
    private val snapshotFiles = ResourceSnapshotFiles(
        xrayRootDir = legacyDataDir,
        scope = scope,
        atomicWrite = ::writeAtomically,
        geoLibrary = appContext.geoLibrary(),
    )
    val dataDir: File
        get() = snapshotFiles.dataDir

    fun status(customResourceFiles: List<TrafficConfigCustomResourceFile> = emptyList()): ResourceFilesStatus {
        return currentStatus(customResourceFiles)
    }

    fun currentStatus(customResourceFiles: List<TrafficConfigCustomResourceFile> = emptyList()): ResourceFilesStatus {
        return snapshotFiles.currentStatus(customResourceFiles)
    }

    fun file(kind: ResourceFileKind): File {
        return snapshotFiles.file(kind)
    }

    fun file(customFile: TrafficConfigCustomResourceFile): File {
        return snapshotFiles.file(customFile)
    }

    fun synchronizeBundledFilesAfterPackageUpdate(resourceFileSource: Int = ResourceFileSourceLoyalsoldierGithub) {
        snapshotFiles.migrateLegacyFilesIfNeeded(resourceFileSource)
        ensureBundledFiles(
            resourceFileSource = resourceFileSource,
            restoreAfterPackageUpdate = true,
        )
    }

    fun ensureBundledFiles(
        resourceFileSource: Int = ResourceFileSourceLoyalsoldierGithub,
        restoreAfterPackageUpdate: Boolean = false,
    ) {
        snapshotFiles.ensureBundledFiles(
            resourceFileSource = resourceFileSource,
            bundledUpdatedAtMillis = appContext.packageUpdatedAtMillis(),
            restoreAfterPackageUpdate = restoreAfterPackageUpdate,
            openAsset = { path -> appContext.assets.open(path) },
            onRestoreFailure = { kind, error ->
                AndroidResourceFileLogger.warn(
                    "Failed to restore bundled resource file: ${kind.fileName}",
                    error,
                )
            },
        )
    }

    fun restoreBundled(
        kind: ResourceFileKind,
        resourceFileSource: Int = ResourceFileSourceLoyalsoldierGithub,
    ) {
        snapshotFiles.restoreBundled(
            kind = kind,
            resourceFileSource = resourceFileSource,
            openAsset = { path -> appContext.assets.open(path) },
        )
        kind.applyPermissions(file(kind))
    }

    fun replace(kind: ResourceFileKind, uri: Uri) {
        snapshotFiles.replace(kind) {
            appContext.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
        }
        kind.applyPermissions(file(kind))
    }

    /** Moves a geo file just downloaded into the shared library; see [ResourceSnapshotFiles.adoptDownloaded]. */
    fun adoptDownloaded(download: ResourceFileUpdateDownload, validators: ResourceFileValidators? = null): Boolean =
        snapshotFiles.adoptDownloaded(download, validators)

    fun geoValidators(download: ResourceFileUpdateDownload): ResourceFileValidators? = snapshotFiles.geoValidators(download)

    fun keepNotModified(download: ResourceFileUpdateDownload): Boolean = snapshotFiles.keepNotModified(download)

    fun replaceCustom(customFile: TrafficConfigCustomResourceFile, uri: Uri) {
        snapshotFiles.replaceCustom(customFile) {
            appContext.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
        }
    }

    fun applyPermissions(kind: ResourceFileKind) {
        kind.applyPermissions(file(kind))
    }

    /** Records that this profile snapshot now contains files for [resourceFileSource]. */
    fun markResourceFileSource(resourceFileSource: Int) {
        snapshotFiles.markResourceFileSource(resourceFileSource)
    }

    fun deleteCustom(customFile: TrafficConfigCustomResourceFile) {
        snapshotFiles.deleteCustom(customFile)
    }

    fun renameCustom(previousFile: TrafficConfigCustomResourceFile, customFile: TrafficConfigCustomResourceFile) {
        snapshotFiles.renameCustom(previousFile, customFile)
    }

    fun preparePaths(
        resourceFileSource: Int = ResourceFileSourceLoyalsoldierGithub,
        restoreBundledFiles: Boolean = true,
    ): XrayResourceFilePaths {
        dataDir.mkdirs()
        snapshotFiles.migrateLegacyFilesIfNeeded(resourceFileSource)
        if (restoreBundledFiles) {
            ensureBundledFiles(resourceFileSource = resourceFileSource)
        }
        return currentPaths()
    }

    fun currentPaths(): XrayResourceFilePaths {
        return XrayResourceFilePaths(
            dataDir = dataDir.absolutePath,
            xrayCorePath = file(ResourceFileKind.XrayCore).absolutePath,
            directCidrIpv4Path = file(ResourceFileKind.DirectCidrIpv4).absolutePath,
            directCidrIpv6Path = file(ResourceFileKind.DirectCidrIpv6).absolutePath,
        )
    }

}

internal data class XrayResourceFilePaths(
    val dataDir: String,
    val xrayCorePath: String,
    val directCidrIpv4Path: String,
    val directCidrIpv6Path: String,
)

/** Identifies one traffic profile's isolated Xray resource snapshot. */
internal typealias XrayResourceFileScope = features.resources.ResourceFileScope

/**
 * The app's geo library: full geo files shared by every profile (downloads gzip-compressed under `xray/geo`, the
 * bundled ones read from the assets), installed on first use.
 */
internal fun Context.geoLibrary(): GeoLibrary {
    val xrayRootDir = File(filesDir, "xray")
    return GeoRuntime.install(xrayRootDir) {
        GeoLibrary(
            xrayRootDir = xrayRootDir,
            openAsset = { path -> assets.open(path) },
            bundleStamp = { packageUpdatedAtMillis().toString() },
        )
    }
}

/** Frees the space of full geo copies and of profiles that are gone; see [features.resources.cleanUpGeoFiles]. */
internal fun Context.cleanUpGeoFiles(liveProfiles: List<XrayResourceFileScope>) {
    features.resources.cleanUpGeoFiles(
        xrayRootDir = File(filesDir, "xray"),
        library = geoLibrary(),
        liveProfiles = liveProfiles,
        bundledUpdatedAtMillis = packageUpdatedAtMillis(),
        openAsset = { path -> assets.open(path) },
        atomicWrite = ::writeAtomically,
        onFailure = { what, error -> AndroidResourceFileLogger.warn("Geo clean-up failed for $what", error) },
    )
}

internal fun Context.xrayResourceFilesDir(scope: XrayResourceFileScope? = null): File {
    geoLibrary()
    return ResourceSnapshotFiles(
        xrayRootDir = File(filesDir, "xray"),
        scope = scope,
        atomicWrite = ::writeAtomically,
    ).dataDir
}

internal fun Context.prepareXrayResourceFilePaths(
    scope: XrayResourceFileScope? = null,
    restoreBundledFiles: Boolean = true,
): XrayResourceFilePaths {
    return AndroidResourceFileStore(this, scope).preparePaths(
        resourceFileSource = scope?.resourceFileSource ?: ResourceFileSourceLoyalsoldierGithub,
        restoreBundledFiles = restoreBundledFiles,
    )
}

@Volatile
private var cachedPackageUpdatedAtMillis: Long? = null

private fun Context.packageUpdatedAtMillis(): Long {
    cachedPackageUpdatedAtMillis?.let { return it }
    return runCatching {
        val time = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager
                .getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
                .lastUpdateTime
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).lastUpdateTime
        }
        if (time > 0) cachedPackageUpdatedAtMillis = time
        time
    }.getOrDefault(0L)
}


internal fun writeAtomically(
    target: File,
    write: (java.io.OutputStream) -> Unit,
) {
    // POSIX rename replaces the old entry atomically.  Deleting the target
    // first made Xray occasionally observe a missing geo file while a
    // profile update was finishing.  Files.move needs API 26 (minSdk is 24).
    writeResourceFileAtomically(
        target,
        replace = { source, destination -> Os.rename(source.absolutePath, destination.absolutePath) },
        write = write,
    )
}

private fun ResourceFileKind.applyPermissions(file: File) {
    if (this == ResourceFileKind.XrayCore) {
        file.setExecutable(true, false)
    }
}

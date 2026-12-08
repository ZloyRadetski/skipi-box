// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources

import features.resources.geo.GeoLibrary
import features.resources.geo.GeoProfileFiles
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Frees the space full geo copies took, at startup, in the background:
 * - every live profile ([liveProfiles]) is bound to its sources, so its full copies go (a download of its own source
 *   moves into the shared library first, once per link);
 * - the folder of a profile that is gone is deleted, once it is a day old (a younger one may belong to a profile
 *   created this moment); nothing is deleted without a live profile, which would mean the list is not loaded;
 * - the copies at the top of the xray folder, handed to the first profile long ago, are dropped;
 * - downloads no profile reads any more, and pieces of interrupted ones, are removed.
 */
fun cleanUpGeoFiles(
    xrayRootDir: File,
    library: GeoLibrary,
    liveProfiles: List<ResourceFileScope>,
    bundledUpdatedAtMillis: Long,
    openAsset: (String) -> InputStream?,
    atomicWrite: (File, (OutputStream) -> Unit) -> Unit,
    nowMillis: Long = System.currentTimeMillis(),
    onFailure: (String, Throwable) -> Unit = { _, _ -> },
) {
    if (liveProfiles.isEmpty()) return
    for (scope in liveProfiles) {
        runCatching {
            ResourceSnapshotFiles(xrayRootDir, scope, atomicWrite, library).ensureBundledFiles(
                resourceFileSource = scope.resourceFileSource,
                bundledUpdatedAtMillis = bundledUpdatedAtMillis,
                restoreAfterPackageUpdate = false,
                openAsset = openAsset,
                onRestoreFailure = { kind, error -> onFailure("profile ${scope.trafficConfigId}: ${kind.fileName}", error) },
            )
        }.onFailure { onFailure("profile ${scope.trafficConfigId}", it) }
    }

    val liveIds = liveProfiles.mapTo(HashSet()) { it.trafficConfigId.toString() }
    val profilesDir = File(xrayRootDir, "profiles")
    profilesDir.listFiles { file -> file.isDirectory }.orEmpty().forEach { folder ->
        val gone = folder.name.toIntOrNull() != null && folder.name !in liveIds
        val newest = folder.walk().maxOfOrNull(File::lastModified) ?: 0L
        if (gone && nowMillis - newest > OrphanAgeMillis) {
            runCatching { check(folder.deleteRecursively()) { "${folder.name} could not be deleted" } }
                .onFailure { onFailure("folder ${folder.name}", it) }
        }
    }

    if (File(xrayRootDir, LegacyMigrationMarkerFileName).isFile) {
        listOf(ResourceFileGeoIpName, ResourceFileGeoSiteName, ResourceFileGeoIpOnlyCnPrivateName).forEach { name ->
            File(xrayRootDir, name).takeIf { it.isFile && GeoProfileFiles(xrayRootDir, library).source(name) == null }?.delete()
        }
    }

    val read = HashSet<String>()
    (listOf(xrayRootDir) + profilesDir.listFiles { file -> file.isDirectory }.orEmpty()).forEach { folder ->
        GeoProfileFiles(folder, library).sources().values.forEach { source -> library.storeKeyOf(source)?.let(read::add) }
    }
    // A download saved this last hour may be one a profile is about to be bound to.
    library.store.keys().filterNot(read::contains)
        .filter { key -> library.store.get(key)?.let { nowMillis - it.savedAtMillis > RecentSaveMillis } ?: true }
        .forEach(library.store::remove)
    library.store.deleteLeftovers()
    library.downloadsDir.listFiles().orEmpty().filter { nowMillis - it.lastModified() > RecentSaveMillis }.forEach(File::delete)
}

private const val OrphanAgeMillis = 24L * 60 * 60 * 1000
private const val RecentSaveMillis = 60L * 60 * 1000
private const val LegacyMigrationMarkerFileName = ".profile-resources-migrated-v1"

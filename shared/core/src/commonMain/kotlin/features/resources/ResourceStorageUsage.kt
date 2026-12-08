// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources

/**
 * What the app's routing files take on the device, in bytes, as the resource screen shows it. Files bundled with the
 * app are inside its package and are not counted here.
 */
data class ResourceStorageUsage(
    /** The profile's own folder: its cut geo files, text lists and custom files. */
    val profileBytes: Long,
    /** The folders of every other profile. */
    val otherProfilesBytes: Long,
    /** Full geo files downloaded from providers' links or picked, kept once whichever profiles read them. */
    val sharedGeoBytes: Long,
    /** Everything else under the routing files folder: caches, unfinished downloads, copies from older versions. */
    val otherBytes: Long,
    /** All of the app's private data, when the host can measure it; 0 hides it. */
    val appDataBytes: Long = 0,
    /** Its biggest folders by path from the data folder, largest first. */
    val appFolders: List<StorageFolder> = emptyList(),
) {
    val totalBytes: Long get() = profileBytes + otherProfilesBytes + sharedGeoBytes + otherBytes
}

/** One folder of the app's data and what it takes. */
data class StorageFolder(val path: String, val bytes: Long)

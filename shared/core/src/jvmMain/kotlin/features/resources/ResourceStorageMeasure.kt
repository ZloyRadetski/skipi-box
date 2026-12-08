// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources

import java.io.File

/** Measures what the routing files under [xrayRootDir] take, with [profileDir] as the profile on screen. */
fun measureResourceStorage(xrayRootDir: File, profileDir: File): ResourceStorageUsage {
    val total = sizeOf(xrayRootDir)
    val profile = sizeOf(profileDir)
    val allProfiles = sizeOf(File(xrayRootDir, "profiles"))
    val shared = sizeOf(File(xrayRootDir, "geo/store"))
    return ResourceStorageUsage(
        profileBytes = profile,
        otherProfilesBytes = (allProfiles - profile).coerceAtLeast(0),
        sharedGeoBytes = shared,
        otherBytes = (total - allProfiles - shared).coerceAtLeast(0),
    )
}

private fun sizeOf(file: File): Long = if (!file.exists()) 0 else file.walk().filter(File::isFile).sumOf(File::length)

/**
 * The biggest folders of the app's data in [dataDir]: each top-level one, and inside `files` and `files/xray` one
 * level deeper, so a single heavy folder shows by its own name. Symbolic links are not followed.
 */
fun measureAppFolders(dataDir: File, limit: Int = 10): Pair<Long, List<StorageFolder>> {
    val sizes = HashMap<String, Long>()
    var total = 0L
    val root = dataDir.toPath()
    java.nio.file.Files.walk(root).use { paths ->
        paths.filter { java.nio.file.Files.isRegularFile(it, java.nio.file.LinkOption.NOFOLLOW_LINKS) }.forEach { path ->
            val size = runCatching { java.nio.file.Files.size(path) }.getOrDefault(0L)
            total += size
            val parts = root.relativize(path).map { it.toString() }
            val depth = when {
                parts.size > 3 && parts[0] == "files" && parts[1] == "xray" -> 3
                parts.size > 2 && parts[0] == "files" -> 2
                parts.size > 1 -> 1
                else -> 0
            }
            if (depth > 0) {
                val key = parts.take(depth).joinToString("/")
                sizes[key] = (sizes[key] ?: 0L) + size
            }
        }
    }
    return total to sizes.entries.sortedByDescending { it.value }.take(limit).map { StorageFolder(it.key, it.value) }
}

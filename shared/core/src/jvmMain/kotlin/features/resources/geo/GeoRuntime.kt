// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * The app's [GeoLibrary], one per xray folder, installed by the host on first use. Rule checks and category
 * suggestions only know a profile's folder; they find the folder's sources through the library of the xray folder
 * it is in.
 */
object GeoRuntime {
    private val libraries = ConcurrentHashMap<String, GeoLibrary>()

    fun install(xrayRootDir: File, create: () -> GeoLibrary): GeoLibrary =
        libraries.computeIfAbsent(xrayRootDir.absoluteFile.path) { create() }

    /** The library of the xray folder [dataDir] is (or is in), or null when none was installed. */
    fun forDir(dataDir: File): GeoLibrary? {
        if (libraries.isEmpty()) return null
        var dir: File? = dataDir.absoluteFile
        while (dir != null) {
            libraries[dir.path]?.let { return it }
            dir = dir.parentFile
        }
        return null
    }

    /** Every category [fileName] of [dataDir] can offer: its source's when it is bound, else the file's own. */
    fun codesOf(dataDir: File, fileName: String): List<String>? = forDir(dataDir)?.profile(dataDir)?.codes(fileName)

    /** Whether rules can read [fileName] of [dataDir]; null without a library. */
    fun isAvailable(dataDir: File, fileName: String): Boolean? = forDir(dataDir)?.profile(dataDir)?.isAvailable(fileName)
}

/**
 * Cuts the geo files of [dataDir] to the categories [xrayConfigJson] reads: call it right before the core starts on
 * that folder. Nothing to do without a library (every file is then whole) or for a config that reads no category.
 */
fun prepareGeoFilesForCore(
    dataDir: File,
    xrayConfigJson: String,
    library: GeoLibrary? = GeoRuntime.forDir(dataDir),
): GeoProfileFiles.Result? {
    library ?: return null
    val required = geoReferencesOf(xrayConfigJson)
    if (required.isEmpty()) return GeoProfileFiles.Result()
    return library.profile(dataDir).materialize(required)
}

/**
 * Cuts the geo files of [dataDir] ahead of Connect, so it finds them ready: for the categories the profile's own
 * config ([profileConfig]) names and the ones the last connect read (the app adds rules of its own). Call it when
 * a profile is selected or its sources changed, never right before the core starts, which cuts for exactly what it
 * reads. Null without a library.
 */
fun prebuildGeoFiles(
    dataDir: File,
    profileConfig: String,
    library: GeoLibrary? = GeoRuntime.forDir(dataDir),
): GeoProfileFiles.Result? {
    library ?: return null
    val profile = library.profile(dataDir)
    val named = geoReferencesInProfileConfig(profileConfig)
    val required = profile.sources().keys.associateWith { fileName ->
        named[fileName].orEmpty() + profile.builtCodes(fileName)
    }.filterValues(Set<String>::isNotEmpty)
    if (required.isEmpty()) return GeoProfileFiles.Result()
    return profile.materialize(required)
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.routing.usecase

import features.resources.geo.GeoRuntime
import java.io.File

/**
 * Reads the geo tags of `dataDir/<fileName>` for the routing suggestion resolvers.
 * Missing or empty files yield no tags instead of an error.
 */
fun geoTagReader(dataDir: File): (String) -> List<String> = { fileName ->
    // A bound file holds only the categories in use: suggestions offer every one of its source.
    GeoRuntime.codesOf(dataDir, fileName) ?: run {
        val file = File(dataDir, fileName)
        if (file.isFile && file.length() > 0) GeoDatParser.parseTags(file) else emptyList()
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import features.resources.geo.GeoRuntime
import features.routing.usecase.GeoDatParser
import java.io.File

/**
 * Whether rules can read the resource file [fileName] of [dataDir]: a geo file bound to a source that is available
 * (the file itself is cut from it when the core starts), or a file with something in it.
 */
fun hasXrayResourceFile(dataDir: File, fileName: String): Boolean {
    GeoRuntime.isAvailable(dataDir, fileName)?.let { return it }
    val file = File(dataDir, fileName)
    return file.isFile && file.length() > 0
}

/** Every category the geo file [fileName] of [dataDir] offers: its source's when it is bound, else its own. */
fun xrayResourceFileTags(dataDir: File, fileName: String): List<String> =
    GeoRuntime.codesOf(dataDir, fileName) ?: GeoDatParser.parseTags(File(dataDir, fileName))

/**
 * Looks a geo tag up in a `.dat` file of [dataDir], for [XrayResourceRoutingRuleValidator]. A rule whose file
 * or tag is not there is reported to [onWarning]: Core would not start with it.
 */
fun fileSystemXrayResourceTagLookup(
    dataDir: File,
    onWarning: (String) -> Unit = {},
): (fileName: String, tag: String, originalRule: String) -> Boolean = lookup@{ fileName, tag, originalRule ->
    if (tag.isBlank()) return@lookup false
    if (!hasXrayResourceFile(dataDir, fileName)) {
        onWarning(
            "Resource file '$fileName' not found or empty in '${dataDir.path}', " +
                "skipping rule '$originalRule' to prevent Xray crash",
        )
        return@lookup false
    }
    val exists = xrayResourceFileTags(dataDir, fileName).any { it.equals(tag, ignoreCase = true) }
    if (!exists) {
        onWarning("Geo tag '$tag' not found in '$fileName', skipping rule '$originalRule' to prevent Xray crash")
    }
    exists
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.nio.file.Files
import java.nio.file.Path

/**
 * Up to 0.5.2 the Windows launcher had the JVM build an application class-data archive in `%LOCALAPPDATA%\SKIPI`
 * (-XX:+AutoCreateSharedArchive). It saved half a second once it existed, but a start without one ran in the JVM's
 * recording mode, which took 12-14 s instead of 1.7 s, and the archive was only written by a normal exit. SKIPI
 * started at login is ended by the Windows shutdown, so for many users the archive never came and every start was
 * slow. The launcher no longer asks for it (see desktopApp/build.gradle.kts); this deletes what it left behind, up to
 * 60 MB. Nothing else in the folder is touched, and a failure changes nothing: the start must go on.
 */
internal fun removeLegacyClassArchive(localAppData: String?, isWindows: Boolean) {
    if (!isWindows || localAppData.isNullOrBlank()) return
    val folder = runCatching { Path.of(localAppData, "SKIPI") }.getOrNull() ?: return
    for (name in listOf("skipi.jsa", "skipi.jsa.build")) {
        runCatching { Files.deleteIfExists(folder.resolve(name)) }
    }
}

/**
 * Ends a short-lived instance (a second start that handed its link over, an elevated relaunch) at once, without
 * shutdown hooks: a caller writes what it still buffers (the log) first.
 */
internal fun endShortLivedInstance(): Nothing {
    Runtime.getRuntime().halt(0)
    error("unreachable")
}

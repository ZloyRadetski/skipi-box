// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout
import java.nio.file.Files
import java.nio.file.Path

/**
 * The launcher keeps the application's class-data archive in `%LOCALAPPDATA%\SKIPI` (see the launcher options in
 * desktopApp/build.gradle.kts). The JVM writes it when the app exits, but it does not create the folder; and the
 * install folder, where the archive used to go, is read-only for a normal user under Program Files, so there the
 * archive was never made and every start loaded and verified every class again (12 s instead of 1.4 s).
 *
 * Returns the folder, or null where it is not used or cannot be made: the start must go on without it.
 */
/**
 * Deletes the class archive when it was not written for [application], and records that the next one will be. The JVM
 * rejects an archive that names jars an update removed and, unlike a missing one, never writes it again, so every later
 * start went without it. This start still runs without an archive; the next one writes it when it exits.
 *
 * Returns true when an archive was deleted. A failure changes nothing: the start must go on.
 */
internal fun dropStaleClassArchive(folder: Path?, application: String): Boolean {
    if (folder == null) return false
    return runCatching {
        val record = folder.resolve("$ClassArchiveFileName.build")
        if (Files.exists(record) && Files.readString(record) == application) return false
        // Fails while this JVM has the archive mapped, which means it is valid; the record then stays as it was.
        val deleted = Files.deleteIfExists(folder.resolve(ClassArchiveFileName))
        Files.writeString(record, application)
        deleted
    }.getOrDefault(false)
}

/** What an archive is tied to: the Java runtime and the exact jars, whose names change with their content. */
internal fun classArchiveApplication(): String =
    listOf(Runtime.version().toString(), System.getProperty("java.class.path").orEmpty()).joinToString("|")

/** The name the launcher options give the archive (see desktopApp/build.gradle.kts). */
private const val ClassArchiveFileName = "skipi.jsa"

/**
 * Ends a short-lived instance (a second start that handed its link over, an elevated relaunch) without the JVM's
 * exit work. A normal exit writes the class archive, and such an instance has loaded a few hundred classes: when
 * no valid archive exists yet, its tiny archive would be taken as valid by the next real start, which then turns
 * the automatic archive off and stays slow until the next update. Runtime.halt still writes the archive; the
 * operating system's exit does not.
 * Neither way out runs shutdown hooks, so a caller writes what it still buffers (the log) first.
 */
internal fun exitWithoutClassArchive(): Nothing {
    if (System.getProperty("os.name").orEmpty().contains("windows", ignoreCase = true)) {
        runCatching {
            val kernel32 = SymbolLookup.libraryLookup("kernel32", Arena.global())
            Linker.nativeLinker()
                .downcallHandle(kernel32.findOrThrow("ExitProcess"), FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT))
                .invokeWithArguments(0)
        }
    }
    Runtime.getRuntime().halt(0)
    error("unreachable")
}

internal fun ensureClassArchiveFolder(localAppData: String?, isWindows: Boolean): Path? {
    if (!isWindows || localAppData.isNullOrBlank()) return null
    return runCatching { Files.createDirectories(Path.of(localAppData, "SKIPI")) }.getOrNull()
}

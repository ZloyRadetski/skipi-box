// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Checker files in one folder of the app's data. A write replaces the file whole, so a crash leaves the old copy; a
 * name with a path in it is refused, so nothing is read or written outside the folder.
 */
class FileCheckerListStore(private val directory: File) : CheckerListStore {
    override fun read(name: String): String? = file(name)?.takeIf(File::isFile)?.let { runCatching { it.readText() }.getOrNull() }

    override fun write(name: String, text: String) {
        val target = file(name) ?: return
        directory.mkdirs()
        val temporary = File(directory, "$name.tmp")
        temporary.writeText(text)
        Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun file(name: String): File? =
        name.takeIf { it.isNotBlank() && it.none { c -> c == '/' || c == '\\' } && it != "." && it != ".." }
            ?.let { File(directory, it) }
}

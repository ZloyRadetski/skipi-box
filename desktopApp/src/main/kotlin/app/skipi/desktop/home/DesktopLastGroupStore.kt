// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.nio.file.Files
import java.nio.file.Path

/** Keeps the id of the server group Home showed last, so it opens again after a restart. */
internal class DesktopLastGroupStore(private val directory: Path) {
    private val file: Path get() = directory.resolve("last-group.txt")

    fun load(): String? = runCatching { Files.readString(file).trim().takeIf(String::isNotEmpty) }.getOrNull()

    /** A failed write only means the previous group opens next time. */
    fun save(groupId: String) {
        runCatching {
            Files.createDirectories(directory)
            writeTextAtomically(file, groupId)
        }
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.ConcurrentHashMap
import platform.moveFileAtomicallyOrReplace

private val writeLocks = ConcurrentHashMap<String, Any>()

/**
 * Replaces [path] with [text] in one step. The text goes to a uniquely named sibling first, so two saves of the same
 * file never share (and delete) one temporary file, and saves of one path are serialised; a failed write leaves
 * the previous file untouched and no temporary behind.
 */
internal fun writeTextAtomically(path: Path, text: String, force: (Path) -> Unit = ::forceToDisk) {
    val target = path.toAbsolutePath().normalize()
    target.parent?.let(Files::createDirectories)
    val lock = writeLocks.computeIfAbsent(target.toString()) { Any() }
    synchronized(lock) {
        val temporary = Files.createTempFile(target.parent, "${target.fileName}.", ".tmp")
        try {
            Files.writeString(temporary, text, StandardCharsets.UTF_8)
            // A move can reach the disk before the data does: a power loss then left an empty file under the name.
            force(temporary)
            moveFileAtomicallyOrReplace(temporary, target)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}

private fun forceToDisk(file: Path) {
    FileChannel.open(file, StandardOpenOption.WRITE).use { it.force(true) }
}

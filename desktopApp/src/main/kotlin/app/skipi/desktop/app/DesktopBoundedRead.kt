// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.resources.Res
import app.skipi.ui.resources.desktop_home_import_file_too_large
import app.skipi.ui.resources.desktop_home_path_not_file
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/** Reads a UTF-8 file the user chose, refusing anything but a regular file of at most [maxBytes]. */
internal fun readDesktopTextAtMost(path: Path, maxBytes: Long): String {
    require(Files.isRegularFile(path)) { desktopText(Res.string.desktop_home_path_not_file) }
    // One byte past the limit tells an oversized file apart, also one that grows while it is read.
    val limit = maxBytes.coerceIn(0L, Int.MAX_VALUE - 1L).toInt()
    val bytes = Files.newInputStream(path).use { input -> input.readNBytes(limit + 1) }
    require(bytes.size <= limit) {
        desktopText(Res.string.desktop_home_import_file_too_large, limit / 1024 / 1024)
    }
    // A decoder of its own reports malformed input, as Files.readString does.
    return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
}

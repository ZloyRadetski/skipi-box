// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package platform

import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * Puts [source] in the place of [target]: in one atomic step where the file system can do that, by a plain
 * replacing move where it cannot. A caller that must never show a missing file moves atomically itself.
 */
fun moveFileAtomicallyOrReplace(source: Path, target: Path) {
    try {
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(source, target, StandardCopyOption.REPLACE_EXISTING)
    }
}

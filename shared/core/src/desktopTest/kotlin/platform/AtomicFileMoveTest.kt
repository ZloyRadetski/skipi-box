// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package platform

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class AtomicFileMoveTest {
    @Test
    fun replacesAnExistingTargetAndRemovesTheSource() {
        val directory = Files.createTempDirectory("atomic-move")
        try {
            val source = directory.resolve("source").also { Files.writeString(it, "new") }
            val target = directory.resolve("target").also { Files.writeString(it, "old") }

            moveFileAtomicallyOrReplace(source, target)

            assertEquals("new", Files.readString(target))
            assertFalse(Files.exists(source))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.backup.AppBackupFile
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** REQ-13: a chosen backup or profile is never read into memory past a size limit. */
class DesktopImportSizeLimitTest {
    private val directory: Path = Files.createTempDirectory("skipi-import-limit-")

    @AfterTest
    fun cleanup() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun aBackupOverTheLimitIsRefused() {
        val file = directory.resolve("backup.json")
        writeDesktopBackup(file, AppBackupFile(format = "test"))

        assertFailsWith<IllegalArgumentException> { readDesktopBackup(file, maxBytes = Files.size(file) - 1) }
        assertEquals("test", readDesktopBackup(file, maxBytes = Files.size(file)).format)
        assertEquals("test", readDesktopBackup(file).format)
    }

    @Test
    fun aProfileOverTheLimitIsRefused() {
        val file = directory.resolve("profile.conf")
        Files.writeString(file, "[General]\n")

        assertTrue(DesktopProfileFiles.read(file, maxBytes = Files.size(file) - 1).isFailure)
        assertEquals("[General]\n", DesktopProfileFiles.read(file, maxBytes = Files.size(file)).getOrThrow())
        assertEquals("[General]\n", DesktopProfileFiles.read(file).getOrThrow())
    }

    @Test
    fun aDirectoryIsNotAProfile() {
        assertTrue(DesktopProfileFiles.read(directory, maxBytes = 1024L).isFailure)
    }
}

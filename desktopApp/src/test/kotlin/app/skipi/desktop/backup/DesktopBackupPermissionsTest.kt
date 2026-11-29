// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.backup.AppBackupFile
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals

/** REQ-13: a backup holds passwords and keys in plain text, so only its owner may read it. */
class DesktopBackupPermissionsTest {
    @Test
    fun aWrittenBackupIsReadableByItsOwnerOnly() {
        // Windows has no POSIX permissions; the file inherits the profile directory's ACL there.
        if ("posix" !in FileSystems.getDefault().supportedFileAttributeViews()) return
        val directory = Files.createTempDirectory("skipi-backup-permissions-")
        try {
            val target = directory.resolve("backup.json")

            writeDesktopBackup(target, AppBackupFile())

            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(target)))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}

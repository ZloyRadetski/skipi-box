// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.test.Test
import kotlin.test.assertTrue

class DesktopClassArchiveTest {
    @Test
    fun theArchiveAndItsRecordLeftByAnEarlierVersionAreDeletedAndTheRestOfTheFolderIsKept() = withLocalAppData { localAppData ->
        val folder = Files.createDirectories(localAppData.resolve("SKIPI"))
        val archive = Files.writeString(folder.resolve("skipi.jsa"), "archive")
        val record = Files.writeString(folder.resolve("skipi.jsa.build"), "record")
        val graphics = Files.writeString(folder.resolve("graphics-acceleration"), "on")

        removeLegacyClassArchive(localAppData.toString(), isWindows = true)

        assertTrue(!archive.exists())
        assertTrue(!record.exists())
        assertTrue(graphics.exists())
    }

    @Test
    fun withNothingToDeleteNoFolderIsMade() = withLocalAppData { localAppData ->
        removeLegacyClassArchive(localAppData.toString(), isWindows = true)

        assertTrue(!localAppData.resolve("SKIPI").exists())
    }

    @Test
    fun offWindowsOrWithoutAFolderNothingIsTouchedAndTheStartGoesOn() = withLocalAppData { localAppData ->
        val folder = Files.createDirectories(localAppData.resolve("SKIPI"))
        val archive = Files.writeString(folder.resolve("skipi.jsa"), "archive")

        removeLegacyClassArchive(localAppData.toString(), isWindows = false)
        removeLegacyClassArchive(null, isWindows = true)
        removeLegacyClassArchive("", isWindows = true)

        assertTrue(archive.exists())
    }

    @Test
    fun anArchiveThatCannotBeDeletedLeavesTheStartGoingOn() = withLocalAppData { localAppData ->
        // A non-empty folder where the archive was: deleting it fails.
        val blocker = Files.createDirectories(localAppData.resolve("SKIPI").resolve("skipi.jsa"))
        Files.writeString(blocker.resolve("inside"), "x")
        val record = Files.writeString(localAppData.resolve("SKIPI").resolve("skipi.jsa.build"), "record")

        removeLegacyClassArchive(localAppData.toString(), isWindows = true)

        assertTrue(!record.exists())
    }

    private fun withLocalAppData(block: (Path) -> Unit) {
        val folder = Files.createTempDirectory("local-app-data")
        try {
            block(folder)
        } finally {
            folder.toFile().deleteRecursively()
        }
    }
}

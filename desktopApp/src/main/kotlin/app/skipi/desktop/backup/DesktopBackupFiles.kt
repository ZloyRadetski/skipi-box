// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.backup.AppBackupFile
import features.backup.decodeAppBackup
import features.backup.encodeAppBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.file.Path
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun defaultDesktopBackupFileName(now: Date = Date()): String =
    "skipi-backup-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(now)}.json"

/** Android allows more, but the whole document is held in memory and the desktop heap is 512 MB. */
internal const val MaxDesktopBackupFileBytes = 64L * 1024 * 1024

/** A backup holds passwords and keys in plain text: the atomic writer creates it readable by its owner only. */
internal fun writeDesktopBackup(path: Path, backup: AppBackupFile) {
    writeTextAtomically(path, encodeAppBackup(backup))
}

internal fun readDesktopBackup(path: Path, maxBytes: Long = MaxDesktopBackupFileBytes): AppBackupFile =
    decodeAppBackup(readDesktopTextAtMost(path, maxBytes))

/**
 * Asks where to save the backup; null means the user cancelled. The modal dialog runs its own event loop, so it is
 * shown off the UI thread: inside a coroutine on the UI dispatcher that loop re-entered the dispatcher and crashed.
 */
internal suspend fun chooseDesktopBackupTarget(title: String): Path? = withContext(Dispatchers.IO) {
    val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
    dialog.file = defaultDesktopBackupFileName()
    dialog.isVisible = true
    val name = dialog.file ?: return@withContext null
    File(dialog.directory, name).toPath()
}

/** Asks which backup to restore; null means the user cancelled. Shown off the UI thread like the save dialog. */
internal suspend fun chooseDesktopBackupSource(title: String): Path? = withContext(Dispatchers.IO) {
    val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
    dialog.isVisible = true
    val name = dialog.file ?: return@withContext null
    File(dialog.directory, name).toPath()
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/** The size Android allows for an imported file. */
internal const val MaxDesktopProfileFileBytes = 32L * 1024 * 1024

/** Explicit user-driven file access for portable SKIPI/Shadowrocket profiles. */
object DesktopProfileFiles {
    private val profileFilter = FileNameExtensionFilter("SKIPI / Shadowrocket profile (*.conf)", "conf")

    suspend fun chooseProfileToOpen(): Path? = runDesktopSwingDialog {
        val chooser = JFileChooser().apply {
            dialogTitle = "Open SKIPI profile"
            fileFilter = profileFilter
            isAcceptAllFileFilterUsed = false
        }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) null else chooser.selectedFile?.toPath()
    }

    suspend fun chooseProfileToSave(): Path? = runDesktopSwingDialog {
        val chooser = JFileChooser().apply {
            dialogTitle = "Save SKIPI profile"
            fileFilter = profileFilter
            isAcceptAllFileFilterUsed = false
            selectedFile = java.io.File("skipi-profile.conf")
        }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) {
            null
        } else {
            val selected = chooser.selectedFile.toPath()
            selected.takeIf { it.fileName.toString().endsWith(".conf", ignoreCase = true) }
                ?: selected.resolveSibling("${selected.fileName}.conf")
        }
    }

    fun read(path: Path, maxBytes: Long = MaxDesktopProfileFileBytes): Result<String> = runCatching {
        readDesktopTextAtMost(path, maxBytes)
    }

    fun write(path: Path, content: String): Result<Unit> = try {
        Files.writeString(path, content, StandardCharsets.UTF_8, CREATE, TRUNCATE_EXISTING)
        Result.success(Unit)
    } catch (error: Throwable) {
        Result.failure(error)
    }
}

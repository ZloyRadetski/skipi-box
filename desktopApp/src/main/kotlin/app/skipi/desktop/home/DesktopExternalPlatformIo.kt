// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.resources.desktop_home_clipboard_no_text
import app.skipi.ui.resources.desktop_home_import_data_too_large
import app.skipi.ui.resources.desktop_home_import_dialog_title
import app.skipi.ui.resources.desktop_link_https_host_required
import app.skipi.ui.resources.desktop_link_https_no_credentials
import app.skipi.ui.resources.desktop_link_mailto_invalid_address
import app.skipi.ui.resources.desktop_link_mailto_single_address
import app.skipi.ui.resources.desktop_link_unsupported_scheme
import app.skipi.ui.resources.desktop_open_link_unsupported
import app.skipi.ui.resources.Res
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import features.proxy.server.list.ExternalLinkMessages
import features.proxy.server.list.requireSafeExternalUri
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.Path

internal data class DesktopImportFile(val name: String, val content: String)

internal fun readDesktopClipboardText(): Result<String> = runCatching {
    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
    val text = clipboard.getData(DataFlavor.stringFlavor) as? String
        ?: error(desktopText(Res.string.desktop_home_clipboard_no_text))
    require(text.toByteArray(StandardCharsets.UTF_8).size <= MaxDesktopImportBytes) {
        desktopText(Res.string.desktop_home_import_data_too_large, MaxDesktopImportBytes / 1024 / 1024)
    }
    text
}

/** Asks for a file and reads it, both off the UI thread; null means the user cancelled. */
internal suspend fun chooseDesktopImportFile(): Result<DesktopImportFile?> = runDesktopFileDialog {
    runCatching {
        val dialog = FileDialog(null as Frame?, desktopText(Res.string.desktop_home_import_dialog_title), FileDialog.LOAD)
        dialog.isVisible = true
        val fileName = dialog.file ?: return@runCatching null
        val file = Path.of(dialog.directory.orEmpty(), fileName).normalize()
        DesktopImportFile(
            name = file.fileName.toString(),
            content = readDesktopTextAtMost(file, MaxDesktopImportBytes.toLong()),
        )
    }
}

private const val MaxDesktopImportBytes = 8 * 1024 * 1024

internal fun openExternalLink(value: String): Result<Unit> = runCatching {
    check(Desktop.isDesktopSupported()) { desktopText(Res.string.desktop_open_link_unsupported) }
    Desktop.getDesktop().browse(requireSafeDesktopExternalUri(value))
}

/**
 * Subscription metadata is remote input. Only web pages and one plain email
 * recipient may be sent to the operating system's external URI handlers.
 */
internal fun requireSafeDesktopExternalUri(value: String): URI = requireSafeExternalUri(
    value,
    ExternalLinkMessages(
        httpsHostRequired = desktopText(Res.string.desktop_link_https_host_required),
        httpsNoCredentials = desktopText(Res.string.desktop_link_https_no_credentials),
        mailtoSingleAddress = desktopText(Res.string.desktop_link_mailto_single_address),
        mailtoInvalidAddress = desktopText(Res.string.desktop_link_mailto_invalid_address),
        unsupportedScheme = desktopText(Res.string.desktop_link_unsupported_scheme),
    ),
)

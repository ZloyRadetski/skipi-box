// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import javax.swing.SwingUtilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shows a modal AWT `FileDialog`, and does the file work that belongs to it, off the UI thread. The dialog runs its
 * own event loop: inside a coroutine on the UI dispatcher that loop re-enters the dispatcher and crashes.
 */
internal suspend fun <T> runDesktopFileDialog(block: () -> T): T = withContext(Dispatchers.IO) { block() }

/**
 * The same for a Swing dialog (`JFileChooser`), which belongs on Swing's event thread: it is posted there as a plain
 * event, outside any coroutine, while the caller waits off the UI thread.
 */
internal suspend fun <T> runDesktopSwingDialog(block: () -> T): T = runDesktopFileDialog {
    var result: Result<T>? = null
    SwingUtilities.invokeAndWait { result = runCatching(block) }
    checkNotNull(result).getOrThrow()
}

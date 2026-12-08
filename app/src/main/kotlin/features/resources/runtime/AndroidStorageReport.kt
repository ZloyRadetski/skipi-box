// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.runtime

import android.content.Context
import features.logs.AppLog
import features.resources.measureAppFolders

/**
 * Logs what the app's private data takes, by its biggest folders: the system only reports the total, and a release
 * build's folder cannot be read from outside.
 */
internal fun Context.logAppStorage(moment: String) {
    runCatching { measureAppFolders(dataDir, limit = 25) }
        .onSuccess { (total, folders) ->
            AppLog.info(
                "AppStorage",
                "App storage ($moment): ${mb(total)}" + folders.joinToString("") { "\n  ${it.path}: ${mb(it.bytes)}" },
            )
        }
        .onFailure { error -> AppLog.warn("AppStorage", "Could not measure the app's storage ($moment)", error) }
}

private fun mb(bytes: Long) = "%.1f MB".format(bytes / 1_000_000.0)

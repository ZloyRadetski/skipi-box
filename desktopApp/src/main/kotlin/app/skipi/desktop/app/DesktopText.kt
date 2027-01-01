// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.resources.Res
import app.skipi.ui.resources.desktop_core_stopped
import app.skipi.ui.resources.desktop_select_working_server_first
import app.skipi.ui.resources.desktop_status_error_markers
import app.skipi.ui.resources.desktop_strategy_group_not_found
import app.skipi.ui.resources.desktop_wait_subscription_update_done
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/**
 * Reads a shared string resource outside composition (status messages built by controllers, runners and
 * event handlers). The text follows the process locale, which [applyDesktopStartupLanguage] and the
 * language setting keep in sync, so it is always in the language the user picked. Inside composition
 * use `stringResource` instead, so the text also follows a language change.
 */
internal fun desktopText(resource: StringResource, vararg args: Any): String =
    runBlocking { getString(resource, *args) }

/** True when a status line reports a failure; [localizedMarkers] is `desktop_status_error_markers`. */
internal fun desktopStatusMessageIsError(message: String, localizedMarkers: String): Boolean {
    val markers = localizedMarkers.split('|').filter(String::isNotBlank) + listOf("failed", "rejected")
    return markers.any { marker -> message.contains(marker, ignoreCase = true) }
}

/**
 * True when a status line must reach the user: a failure, a tunnel that stopped by itself, or a request that was not
 * carried out. Progress and success lines are not.
 */
internal fun desktopMessageNeedsAttention(message: String): Boolean = message.isNotBlank() && (
    desktopStatusMessageIsError(message, desktopText(Res.string.desktop_status_error_markers)) ||
        message.startsWith(desktopText(Res.string.desktop_core_stopped, "").trim()) ||
        message == desktopText(Res.string.desktop_select_working_server_first) ||
        message == desktopText(Res.string.desktop_strategy_group_not_found) ||
        message == desktopText(Res.string.desktop_wait_subscription_update_done)
    )

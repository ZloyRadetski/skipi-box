// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.desktop_core_connecting
import app.skipi.ui.resources.desktop_core_local_tunnel_stopped
import app.skipi.ui.resources.desktop_core_stopped
import app.skipi.ui.resources.desktop_core_tunnel_started
import app.skipi.ui.resources.desktop_select_working_server_first
import app.skipi.ui.resources.error_skipi_core_start_failed
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DesktopNoticesTest {
    @Test
    fun failuresAndATunnelThatStoppedByItselfAreShownProgressIsNot() {
        val processLocale = Locale.getDefault()
        try {
            for (tag in listOf("en", "ru", "fa", "zh", "zh-CN")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                for (message in listOf(
                    desktopText(Res.string.error_skipi_core_start_failed, "x"),
                    desktopText(Res.string.desktop_core_stopped, "x"),
                    desktopText(Res.string.desktop_select_working_server_first),
                )) assertTrue(desktopMessageNeedsAttention(message), "$tag: $message")
                for (message in listOf(
                    "",
                    desktopText(Res.string.desktop_core_connecting),
                    desktopText(Res.string.desktop_core_tunnel_started),
                    desktopText(Res.string.desktop_core_local_tunnel_stopped),
                )) assertFalse(desktopMessageNeedsAttention(message), "$tag: $message")
            }
        } finally {
            Locale.setDefault(processLocale)
        }
    }

    @Test
    fun aFailedConnectIsShownAndLeavesByItself() = runComposeUiTest {
        val failure = desktopText(Res.string.error_skipi_core_start_failed, "port is busy")
        val notices = DesktopNotices()
        var message by mutableStateOf("")
        setContent {
            CompositionLocalProvider(LocalDesktopThemeMode provides DesktopThemeMode.Light) {
                DesktopAppTheme {
                    DesktopFailureNotices(notices, { message })
                    DesktopNoticeHost(notices)
                }
            }
        }
        mainClock.autoAdvance = false
        message = failure
        mainClock.advanceTimeBy(200)
        onNodeWithText(failure).assertExists()

        mainClock.advanceTimeBy(DesktopNoticeMillis + 100)
        onNodeWithText(failure).assertDoesNotExist()
    }

    @Test
    fun aClickDismissesTheNotice() = runComposeUiTest {
        val notices = DesktopNotices()
        setContent { DesktopAppTheme { DesktopNoticeHost(notices) } }
        mainClock.autoAdvance = false
        notices.show("HTTP 404")
        mainClock.advanceTimeBy(200)
        onNodeWithText("HTTP 404").performClick()
        mainClock.advanceTimeBy(200)
        onNodeWithText("HTTP 404").assertDoesNotExist()
    }
}

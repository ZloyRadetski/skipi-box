// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.dp
import app.skipi.app.home.ProxyHomeAction
import app.skipi.app.home.ProxyHomeActionId
import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyHomeDisplayOptions
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.ProxyServerSummary
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_delete
import app.skipi.ui.resources.common_edit_short
import app.skipi.ui.resources.home_pin_server
import app.skipi.ui.resources.home_ping_server
import app.skipi.ui.resources.home_select_server
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ServerRowMenuLayoutTest {
    private fun text(resource: StringResource) = runBlocking { getString(resource) }

    @Test
    fun frequentCommandsGoOnTopDeleteLastAndArrowsStayAtTheBottom() {
        val layout = serverMenuLayout(
            listOf("ping", "copy:FullJson", "show-qr", "edit", "delete", "pin", "select", "move-up", "move-down"),
        )
        assertEquals(listOf("ping", "edit", "pin"), layout.quick)
        assertEquals(listOf("select", "copy:FullJson", "show-qr", "delete"), layout.rows)
        assertEquals(listOf("move-up", "move-down"), layout.moves)
    }

    @Test
    fun shareComesBeforeTheOtherCopies() {
        val layout = serverMenuLayout(listOf("ping", "copy:FullJson", "copy:Url", "show-qr", "edit", "delete", "select"))
        assertEquals(listOf("select", "copy:Url", "copy:FullJson", "show-qr", "delete"), layout.rows)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theQuickCommandsShareOneLineAndStillWork() = runComposeUiTest {
        val sent = mutableListOf<ProxyHomeAction>()
        val server = ProxyServerSummary(id = "7", title = "Berlin", address = "a.example:443", protocol = "vless")
        val context = ServerRowContext(
            sortMode = ProxyHomeSortMode.Default,
            searchQuery = "",
            availableActions = ProxyHomeActionId.entries.toSet(),
            busyActions = emptySet(),
            availableCopyFormats = setOf(ProxyHomeCopyFormat.Url),
            displayOptions = ProxyHomeDisplayOptions(),
        )
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                Box {
                    ServerListItem(server, context, 1, 3, onAction = { sent += it }, modifier = Modifier.width(360.dp))
                }
            }
        }
        onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick)).performSemanticsAction(SemanticsActions.OnLongClick)
        waitForIdle()
        fun SemanticsNodeInteraction.bounds(): Rect = fetchSemanticsNode().boundsInRoot
        val ping = onNodeWithText(text(Res.string.home_ping_server)).bounds()
        val edit = onNodeWithText(text(Res.string.common_edit_short)).bounds()
        val pin = onNodeWithText(text(Res.string.home_pin_server)).bounds()
        assertEquals(ping.top, edit.top)
        assertEquals(ping.top, pin.top)
        val select = onNodeWithText(text(Res.string.home_select_server)).bounds()
        val delete = onNodeWithText(text(Res.string.common_delete)).bounds()
        val up = onNodeWithContentDescription("↑").bounds()
        assertTrue(select.top >= ping.bottom && delete.top >= select.bottom && up.top >= delete.bottom)

        onNodeWithText(text(Res.string.common_edit_short)).performClick()
        assertEquals(listOf<ProxyHomeAction>(ProxyHomeAction.EditServer("7")), sent)
    }
}

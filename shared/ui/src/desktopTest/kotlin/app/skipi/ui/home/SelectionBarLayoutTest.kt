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
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.skipi.app.home.ProxyHomeAction
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_cancel
import app.skipi.ui.resources.common_delete
import app.skipi.ui.resources.home_pin_server
import app.skipi.ui.resources.home_ping_server
import app.skipi.ui.resources.home_select_all_short
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

class SelectionBarLayoutTest {
    private fun text(resource: StringResource) = runBlocking { getString(resource) }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun cancelAndSelectAllHeadTheBarAndTheThreeActionsShareOneRow() = runComposeUiTest {
        val sent = mutableListOf<ProxyHomeAction>()
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                Box(Modifier.width(360.dp)) {
                    SelectionBar(
                        count = 3, allPinned = false, canPing = true, canPin = true, canDelete = true,
                        onCancel = { sent += ProxyHomeAction.ClearServerMarks },
                        onSelectAll = { sent += ProxyHomeAction.MarkAllServers },
                        onPing = {}, onPin = {}, onDelete = {},
                    )
                }
            }
        }
        fun SemanticsNodeInteraction.bounds(): Rect = fetchSemanticsNode().boundsInRoot
        val cancel = onNodeWithContentDescription(text(Res.string.common_cancel))
        val all = onNodeWithText(text(Res.string.home_select_all_short))
        val ping = onNodeWithText(text(Res.string.home_ping_server))
        val pin = onNodeWithText(text(Res.string.home_pin_server))
        val delete = onNodeWithText(text(Res.string.common_delete))
        assertTrue(cancel.bounds().right < all.bounds().left)
        assertEquals(ping.bounds().top, pin.bounds().top)
        assertEquals(ping.bounds().top, delete.bounds().top)
        assertEquals(ping.bounds().width, delete.bounds().width, absoluteTolerance = 1f)
        assertTrue(ping.bounds().top >= all.bounds().bottom)

        cancel.performClick()
        all.performClick()
        assertEquals(listOf(ProxyHomeAction.ClearServerMarks, ProxyHomeAction.MarkAllServers), sent)
    }
}

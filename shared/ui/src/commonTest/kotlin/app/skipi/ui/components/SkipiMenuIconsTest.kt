// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.components

import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyHomeImportSource
import app.skipi.app.home.ProxyHomeServerKind
import app.skipi.app.home.ProxyHomeServerTool
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.ui.home.groupMenuActionIcon
import app.skipi.ui.home.homeMenuActionIcon
import app.skipi.ui.home.serverMenuActionIcon
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class SkipiMenuIconsTest {
    @Test
    fun aRowKeepsItsOwnIconAndMarksSelectionAtTheEnd() {
        val item = SkipiMenuItem(title = "Name", icon = SkipiMenuIcons.Edit, selected = true)
        assertEquals(SkipiMenuIcons.Edit, item.leadingIcon())
        assertEquals(true, item.hasTrailingCheck())
    }

    @Test
    fun aChoiceWithoutAnIconShowsItsStateOnTheLeftOnly() {
        val chosen = SkipiMenuItem(title = "5s", selected = true)
        val other = SkipiMenuItem(title = "1s")
        assertEquals(SkipiMenuIcons.Chosen, chosen.leadingIcon())
        assertEquals(SkipiMenuIcons.NotChosen, other.leadingIcon())
        assertEquals(false, chosen.hasTrailingCheck())
    }

    @Test
    fun everyCommandOfTheHomeMenusHasAnIconOfItsOwnKind() {
        val server = listOf("ping", "show-qr", "edit", "delete", "pin", "unpin", "select") +
            ProxyHomeCopyFormat.entries.map { "copy:" + it.name }
        server.forEach { assertNotEquals(SkipiMenuIcons.NotChosen, serverMenuActionIcon(it), it) }
        assertNotEquals(serverMenuActionIcon("edit"), serverMenuActionIcon("delete"))
        assertEquals(SkipiMenuIcons.Share, serverMenuActionIcon("copy:" + ProxyHomeCopyFormat.Url.name))

        val home = listOf("add-subscription", "add-server", "refresh-subscription", "refresh-all-subscriptions", "sort", "server-tools") +
            ProxyHomeServerKind.entries.map { "server:" + it.name } +
            ProxyHomeImportSource.entries.map { "import:" + it.name } +
            ProxyHomeSortMode.entries.map { "sort:" + it.name } +
            ProxyHomeServerTool.entries.map { "tool:" + it.name }
        home.forEach { assertNotEquals(SkipiMenuIcons.NotChosen, homeMenuActionIcon(it), it) }

        listOf("test", "edit", "delete", "move-up", "move-down")
            .forEach { assertNotEquals(SkipiMenuIcons.NotChosen, groupMenuActionIcon(it), it) }
    }
}

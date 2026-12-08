// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import app.skipi.app.home.ProxyHomeActionId
import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyHomeDisplayOptions
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.ProxyServerSummary
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerRowMenuTest {
    private val server = ProxyServerSummary(
        id = "7",
        title = "Berlin",
        address = "a.example:443",
        protocol = "vless",
        availableCopyFormats = setOf(ProxyHomeCopyFormat.Url, ProxyHomeCopyFormat.QrCode),
    )

    private fun context(
        actions: Set<ProxyHomeActionId> = ProxyHomeActionId.entries.toSet(),
        busy: Set<ProxyHomeActionId> = emptySet(),
        sort: ProxyHomeSortMode = ProxyHomeSortMode.Default,
        search: String = "",
        sectionsShown: Boolean = false,
        sectionsEditable: Boolean = false,
    ) = ServerRowContext(
        sortMode = sort,
        searchQuery = search,
        availableActions = actions,
        busyActions = busy,
        availableCopyFormats = setOf(ProxyHomeCopyFormat.Url, ProxyHomeCopyFormat.QrCode),
        displayOptions = ProxyHomeDisplayOptions(),
        sectionsShown = sectionsShown,
        sectionsEditable = sectionsEditable,
    )

    @Test
    fun middleRowOffersCopyOneQrEditDeleteAndBothMoves() {
        assertEquals(
            listOf("ping", "copy:Url", "show-qr", "edit", "delete", "pin", "select", "move-up", "move-down"),
            serverMenuActionIds(server, context(), serverIndex = 1, totalServers = 3),
        )
    }

    @Test
    fun pingIsOfferedForThisServerUnlessItIsBeingMeasuredOrCannotBeTested() {
        assertEquals(true, "ping" in serverMenuActionIds(server, context(), 1, 3))
        assertEquals(false, "ping" in serverMenuActionIds(server.copy(latencyTesting = true), context(), 1, 3))
        assertEquals(false, "ping" in serverMenuActionIds(server.copy(canTest = false), context(), 1, 3))
        assertEquals(false, "ping" in serverMenuActionIds(server, context(busy = setOf(ProxyHomeActionId.TestServer)), 1, 3))
    }

    @Test
    fun edgeRowsOfferOnlyTheValidMoveAndSearchOrSortingDisablesMoving() {
        assertEquals(false, "move-up" in serverMenuActionIds(server, context(), 0, 3))
        assertEquals(false, "move-down" in serverMenuActionIds(server, context(), 2, 3))
        val sorted = serverMenuActionIds(server, context(sort = ProxyHomeSortMode.Name), 1, 3)
        assertEquals(false, "move-up" in sorted || "move-down" in sorted)
        val searching = serverMenuActionIds(server, context(search = "ber"), 1, 3)
        assertEquals(false, "move-up" in searching || "move-down" in searching)
    }

    @Test
    fun unavailableOrBusyActionsDisappearFromTheMenu() {
        val none = serverMenuActionIds(server, context(actions = emptySet()), 1, 3)
        assertEquals(emptyList(), none)
        val busyDelete = serverMenuActionIds(server, context(busy = setOf(ProxyHomeActionId.DeleteServer)), 1, 3)
        assertEquals(false, "delete" in busyDelete)
        assertEquals(true, "edit" in busyDelete)
    }

    @Test
    fun aStrategyGroupsMenuHasNoMemberPicker() {
        val menu = serverMenuActionIds(server.copy(isStrategyGroup = true), context(), 1, 3)
        assertEquals(false, "strategy-members" in menu)
    }

    @Test
    fun aPinnedServerOffersToBeUnpinned() {
        val menu = serverMenuActionIds(server.copy(pinned = true), context(), 1, 3)
        assertEquals(true, "unpin" in menu)
        assertEquals(false, "pin" in menu)
    }

    @Test
    fun selectingSeveralServersIsOfferedWhenTheyCanBeDeletedOrPingedTogether() {
        fun offered(vararg actions: ProxyHomeActionId) =
            "select" in serverMenuActionIds(server, context(actions = actions.toSet()), 1, 3)
        assertEquals(true, offered(ProxyHomeActionId.DeleteServer))
        assertEquals(true, offered(ProxyHomeActionId.TestVisibleServers))
        assertEquals(true, offered(ProxyHomeActionId.PinServer))
        assertEquals(false, offered(ProxyHomeActionId.EditServer))
    }

    @Test
    fun aServerOfASubscriptionWhoseSectionsCanBeEditedCanBeMovedToASection() {
        assertEquals(true, "move-to-section" in serverMenuActionIds(server, context(sectionsEditable = true), 1, 3))
        assertEquals(false, "move-to-section" in serverMenuActionIds(server, context(), 1, 3))
        val withoutRight = context(actions = ProxyHomeActionId.entries.toSet() - ProxyHomeActionId.EditSections, sectionsEditable = true)
        assertEquals(false, "move-to-section" in serverMenuActionIds(server, withoutRight, 1, 3))
    }

    @Test
    fun inSectionsAServerMovesPastItsNeighboursInItsOwnSectionOnly() {
        val sections = context(sectionsShown = true, sectionsEditable = true)
        val moves = { neighbors: ServerNeighbors? ->
            serverMenuActionIds(server, sections, 5, 9, neighbors).filter { it.startsWith("move-") && it != "move-to-section" }
        }

        assertEquals(listOf("move-up", "move-down"), moves(ServerNeighbors(above = "6", below = "8")))
        assertEquals(listOf("move-down"), moves(ServerNeighbors(above = null, below = "8")))
        assertEquals(emptyList(), moves(ServerNeighbors(above = null, below = null)))
        assertEquals(emptyList(), moves(null))
    }

    @Test
    fun inSectionsMovingNeedsTheDefaultSortNoSearchAndReordering() {
        val neighbors = ServerNeighbors(above = "6", below = "8")
        fun moves(context: ServerRowContext) = serverMenuActionIds(server, context, 5, 9, neighbors)
            .filter { it == "move-up" || it == "move-down" }

        assertEquals(emptyList(), moves(context(sectionsShown = true, sort = ProxyHomeSortMode.Latency)))
        assertEquals(emptyList(), moves(context(sectionsShown = true, search = "x")))
        assertEquals(
            emptyList(),
            moves(context(sectionsShown = true, actions = ProxyHomeActionId.entries.toSet() - ProxyHomeActionId.ReorderServer)),
        )
    }

    @Test
    fun inSectionsAnArrowDropsTheServerOnItsNeighbour() {
        val actions = mutableListOf<app.skipi.app.home.ProxyHomeAction>()
        val neighbors = ServerNeighbors(above = "6", below = "8")

        handleServerMenuAction("move-up", server, { actions += it }, neighbors = neighbors)
        handleServerMenuAction("move-down", server, { actions += it }, neighbors = neighbors)

        assertEquals<List<app.skipi.app.home.ProxyHomeAction>>(
            listOf(
                app.skipi.app.home.ProxyHomeAction.ReorderServer("7", "6"),
                app.skipi.app.home.ProxyHomeAction.ReorderServer("7", "8"),
            ),
            actions,
        )
    }
}

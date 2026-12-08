// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SubscriptionSectionEditingTest {
    private val youtube = SubscriptionSection(id = "yt", title = "YouTube")
    private val gov = SubscriptionSection(id = "gov", title = "ГосУслуги")

    @Test
    fun movingAServerReplacesItsEarlierMove() {
        val once = SubscriptionSectionEdits().withServerMoved(serverId = 7, serverName = "Турция", sectionId = "yt")
        val twice = once.withServerMoved(serverId = 7, serverName = "Турция", sectionId = "")

        assertEquals(listOf(SubscriptionServerMove(7, "Турция", "yt")), once.moves)
        assertEquals(listOf(SubscriptionServerMove(7, "Турция", "")), twice.moves)
    }

    @Test
    fun aNewSectionGetsAnUnusedIdAndCanTakeAServerAtOnce() {
        val (edits, id) = SubscriptionSectionEdits(own = listOf(SubscriptionSection(id = "own-1", title = "A")))
            .withNewSection(title = "  Игры  ", icon = "games", providerSections = listOf(youtube))
        val withServer = edits.withServerMoved(serverId = 3, serverName = "DE", sectionId = id)

        assertEquals("own-2", id)
        assertEquals(SubscriptionSection(id = "own-2", title = "Игры", icon = "games", collapsed = false), edits.own.last())
        assertEquals("own-2", withServer.moves.single().sectionId)
    }

    @Test
    fun renamingAndANewIconChangeOwnSectionsAndLooksOfTheProvidersOnes() {
        val own = SubscriptionSection(id = "own-1", title = "A")
        val edits = SubscriptionSectionEdits(own = listOf(own))
            .withSectionTitle("own-1", "Игры")
            .withSectionIcon("own-1", "🎮")
            .withSectionTitle("yt", "Ютуб")
            .withSectionIcon("yt", "flag:de")

        assertEquals(SubscriptionSection(id = "own-1", title = "Игры", icon = "🎮"), edits.own.single())
        assertEquals(SubscriptionSectionLook(title = "Ютуб", icon = "flag:de"), edits.looks["yt"])
    }

    @Test
    fun movingASectionSwapsItWithItsNeighbourInTheShownOrder() {
        val edits = SubscriptionSectionEdits().withSectionMoved(shownOrder = listOf("yt", "gov", "own-1"), sectionId = "own-1", offset = -1)

        assertEquals(listOf("yt", "own-1", "gov"), edits.order)
        assertEquals(edits, edits.withSectionMoved(shownOrder = edits.order, sectionId = "yt", offset = -1))
    }

    @Test
    fun hidingAProvidersSectionAndDeletingAnOwnOneTakesItsMovesWithIt() {
        val edits = SubscriptionSectionEdits(
            own = listOf(SubscriptionSection(id = "own-1", title = "A")),
            order = listOf("own-1", "yt"),
            looks = mapOf("yt" to SubscriptionSectionLook(title = "T")),
            moves = listOf(SubscriptionServerMove(1, "a", "own-1"), SubscriptionServerMove(2, "b", "yt")),
        )

        val deleted = edits.withSectionRemoved("own-1")
        val hidden = edits.withSectionRemoved("yt")

        assertTrue(deleted.own.isEmpty())
        assertEquals(listOf("yt"), deleted.order)
        assertEquals(listOf(SubscriptionServerMove(2, "b", "yt")), deleted.moves)
        assertEquals(setOf("yt"), hidden.hidden)
        assertEquals(listOf(SubscriptionServerMove(1, "a", "own-1")), hidden.moves)
        assertEquals(emptyMap(), hidden.looks)
    }

    @Test
    fun removingASectionForgetsItsPlaceAndOpenState() {
        val edits = SubscriptionSectionEdits(serversAbove = mapOf("yt" to 1, "gov" to 0), expanded = mapOf("yt" to true))

        val hidden = edits.withSectionRemoved("yt")

        assertEquals(mapOf("gov" to 0), hidden.serversAbove)
        assertEquals(emptyMap(), hidden.expanded)
    }

    @Test
    fun movingASectionTakesItsNeighboursPlaceAmongTheServers() {
        // gov sits above every server in no section, yt after them all.
        val edits = SubscriptionSectionEdits(order = listOf("gov", "yt"), serversAbove = mapOf("gov" to 0))

        val moved = edits.withSectionMoved(shownOrder = listOf("gov", "yt"), sectionId = "yt", offset = -1)

        assertEquals(listOf("yt", "gov"), moved.order)
        assertEquals(mapOf("yt" to 0), moved.serversAbove)
    }

    @Test
    fun arrangingSectionsKeepsTheirOrderAndPlacesAndAtTheEndMeansAfterEveryServer() {
        val edits = SubscriptionSectionEdits(order = listOf("hidden-one", "yt"), serversAbove = mapOf("yt" to 3, "gone" to 1))

        val arranged = edits.withSectionsArranged(listOf("gov" to 0, "own-1" to 2, "yt" to null))

        assertEquals(listOf("gov", "own-1", "yt", "hidden-one"), arranged.order)
        assertEquals(mapOf("gone" to 1, "gov" to 0, "own-1" to 2), arranged.serversAbove)
    }

    @Test
    fun aSectionIsOpenAsTheUserLeftItElseAsItsProviderSays() {
        val edits = SubscriptionSectionEdits().withSectionExpanded("yt", true).withSectionExpanded("gov", false)

        assertEquals(mapOf("yt" to true, "gov" to false), edits.expanded)
        assertTrue(edits.isSectionExpanded(youtube.copy(collapsed = true)))
        assertEquals(false, edits.isSectionExpanded(gov.copy(collapsed = false)))
        assertTrue(SubscriptionSectionEdits().isSectionExpanded(gov.copy(collapsed = false)))
    }
}

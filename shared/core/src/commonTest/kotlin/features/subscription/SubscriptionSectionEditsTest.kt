// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SubscriptionSectionEditsTest {

    @Test
    fun editsRoundTripAndNoEditsAreStoredAsEmptyText() {
        val edits = SubscriptionSectionEdits(
            own = listOf(SubscriptionSection(id = "own-1", title = "Игры", icon = "games")),
            looks = mapOf("yt" to SubscriptionSectionLook(title = "Ютуб")),
            hidden = setOf("gov"),
            order = listOf("own-1", "yt"),
            moves = listOf(SubscriptionServerMove(serverId = 7, serverName = "Турция", sectionId = "own-1")),
            serversAbove = mapOf("yt" to 2),
            expanded = mapOf("yt" to true, "own-1" to false),
        )

        assertEquals(edits, decodeStoredSubscriptionSectionEdits(encodeStoredSubscriptionSectionEdits(edits)))
        assertEquals("", encodeStoredSubscriptionSectionEdits(SubscriptionSectionEdits()))
        assertTrue(SubscriptionSectionEdits().isEmpty)
        assertEquals(SubscriptionSectionEdits(), decodeStoredSubscriptionSectionEdits(""))
        assertEquals(SubscriptionSectionEdits(), decodeStoredSubscriptionSectionEdits("[broken"))
    }

    @Test
    fun aPlaceOrAnOpenStateAloneIsAnEdit() {
        assertTrue(!SubscriptionSectionEdits(serversAbove = mapOf("yt" to 0)).isEmpty)
        assertTrue(!SubscriptionSectionEdits(expanded = mapOf("yt" to true)).isEmpty)
    }

    @Test
    fun editsStoredBeforePlacesAndOpenStatesStillRead() {
        val old = """{"order":["yt","gov"],"hidden":["x"]}"""

        assertEquals(
            SubscriptionSectionEdits(order = listOf("yt", "gov"), hidden = setOf("x")),
            decodeStoredSubscriptionSectionEdits(old),
        )
    }

    @Test
    fun theProvidersLayoutIsFollowedUnlessTheUserTurnedItOffAndThatChoiceIsKept() {
        val off = SubscriptionSectionEdits(followProvider = false)

        assertTrue(SubscriptionSectionEdits().followProvider)
        assertTrue(decodeStoredSubscriptionSectionEdits("""{"order":["yt"]}""").followProvider)
        assertTrue(!off.isEmpty)
        assertEquals(off, decodeStoredSubscriptionSectionEdits(encodeStoredSubscriptionSectionEdits(off)))
    }

    @Test
    fun turningFollowingOnDeletesTheUsersChangesAndOwnSectionsButKeepsWhatIsOpen() {
        val arranged = SubscriptionSectionEdits(
            own = listOf(SubscriptionSection(id = "own-1", title = "Игры")),
            looks = mapOf("yt" to SubscriptionSectionLook(title = "Ютуб")),
            hidden = setOf("gov"),
            order = listOf("own-1", "yt"),
            moves = listOf(SubscriptionServerMove(serverId = 7, serverName = "Турция", sectionId = "own-1")),
            serversAbove = mapOf("yt" to 2),
            expanded = mapOf("yt" to true),
            followProvider = false,
        )

        assertEquals(SubscriptionSectionEdits(expanded = mapOf("yt" to true)), arranged.withFollowProvider(true))
        assertEquals(arranged, arranged.withFollowProvider(false))
    }

    @Test
    fun whileFollowingTheStoredChangesAreNotShownAndTurningItOffBringsThemBack() {
        val stored = SubscriptionSectionEdits(hidden = setOf("gov"), order = listOf("yt"), expanded = mapOf("yt" to true))

        assertEquals(SubscriptionSectionEdits(expanded = mapOf("yt" to true)), stored.shown)
        assertEquals(stored.copy(followProvider = false), stored.withFollowProvider(false))
        assertEquals(stored.copy(followProvider = false), stored.copy(followProvider = false).shown)
    }
}

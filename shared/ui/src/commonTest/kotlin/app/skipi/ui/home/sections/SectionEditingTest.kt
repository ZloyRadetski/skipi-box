// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home.sections

import app.skipi.app.home.ProxyHomeServerSection
import features.subscription.SubscriptionSection
import features.subscription.SubscriptionSectionEdits
import features.subscription.SubscriptionSectionLook
import kotlin.test.Test
import kotlin.test.assertEquals

class SectionEditingTest {
    private fun section(id: String, own: Boolean = false) = ProxyHomeServerSection(
        id = id, title = id, icon = "", servers = emptyList(), expanded = true, own = own, containsSelected = false,
    )

    @Test
    fun aMiddleProviderSectionCanBeRenamedReIconedMovedBothWaysAndHidden() {
        assertEquals(
            listOf("edit", "move-up", "move-down", "hide"),
            sectionMenuActionIds(section("yt"), index = 1, count = 3, edited = false),
        )
    }

    @Test
    fun anOwnSectionIsDeletedAndTheEdgesMoveOneWay() {
        assertEquals(listOf("edit", "move-down", "delete"), sectionMenuActionIds(section("own-1", own = true), 0, 2, false))
        assertEquals(listOf("edit", "move-up", "hide"), sectionMenuActionIds(section("yt"), 1, 2, false))
        assertEquals(listOf("edit", "hide"), sectionMenuActionIds(section("yt"), 0, 1, false))
    }

    @Test
    fun resettingToTheProvidersSectionsIsOfferedOnceSomethingWasChanged() {
        assertEquals("reset", sectionMenuActionIds(section("yt"), 0, 1, edited = true).last())
    }

    @Test
    fun aServerCanGoToEverySectionStillShownEvenAnEmptyOneWithTheUsersLooksAndOrder() {
        val targets = sectionMoveTargets(
            sections = listOf(
                SubscriptionSection(id = "yt", title = "YouTube", icon = "youtube"),
                SubscriptionSection(id = "gov", title = "Gov"),
                SubscriptionSection(id = "games", title = "Games"),
            ),
            edits = SubscriptionSectionEdits(
                own = listOf(SubscriptionSection(id = "own-1", title = "Mine", icon = "star")),
                hidden = setOf("gov"),
                order = listOf("own-1", "games"),
                looks = mapOf("yt" to SubscriptionSectionLook(title = "Ютуб")),
            ),
        )

        assertEquals(
            listOf(
                SectionTarget("own-1", "Mine", "star"),
                SectionTarget("games", "Games", ""),
                SectionTarget("yt", "Ютуб", "youtube"),
            ),
            targets,
        )
    }

    @Test
    fun aNewSectionMadeFromAServersMenuTakesThatServer() {
        val edits = sectionEditorResult(
            edits = SubscriptionSectionEdits(),
            providerSections = emptyList(),
            sectionId = null,
            title = "Игры",
            icon = "games",
            serverId = "5",
            serverName = "DE 1",
        )

        assertEquals("own-1", edits?.own?.single()?.id)
        assertEquals("own-1", edits?.moves?.single()?.sectionId)
        assertEquals(5, edits?.moves?.single()?.serverId)
    }

    @Test
    fun editingAProvidersSectionStoresOnlyWhatChangedAndABlankTitleSavesNothing() {
        val youtube = SubscriptionSection(id = "yt", title = "YouTube", icon = "youtube")
        val iconOnly = sectionEditorResult(SubscriptionSectionEdits(), listOf(youtube), "yt", "YouTube", "🎬", null, null)

        assertEquals(mapOf("yt" to SubscriptionSectionLook(icon = "🎬")), iconOnly?.looks)
        assertEquals(null, sectionEditorResult(SubscriptionSectionEdits(), listOf(youtube), "yt", "  ", "", null, null))
    }
}

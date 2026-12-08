// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import features.subscription.SubscriptionSection
import features.subscription.SubscriptionSectionEdits
import features.subscription.SubscriptionSectionLook
import features.subscription.SubscriptionServerMove
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProxyHomeServerSectionsTest {
    private val turkey = server(1, "Турция")
    private val ytDe = server(2, "YT Германия")
    private val ytNl = server(3, "YT Нидерланды")
    private val moscow = server(4, "Москва")
    private val servers = listOf(turkey, ytDe, ytNl, moscow)
    private val youtube = SubscriptionSection(id = "yt", title = "YouTube", icon = "youtube", servers = listOf("YT *"))
    private val gov = SubscriptionSection(id = "gov", title = "ГосУслуги", collapsed = false, servers = listOf("Москва", "YT Германия"))

    @Test
    fun serversInNoSectionComeFirstAndEachSectionKeepsTheListOrder() {
        val layout = layout(sections = listOf(youtube, gov))!!

        assertEquals(listOf(turkey), layout.ungrouped)
        assertEquals(listOf("yt", "gov"), layout.sections.map { it.id })
        assertEquals(listOf(ytDe, ytNl), layout.sections[0].servers)
        // A server named by two sections is in both.
        assertEquals(listOf(ytDe, moscow), layout.sections[1].servers)
        assertEquals(listOf(false, true), layout.sections.map { it.expanded })
        assertEquals(listOf("youtube", ""), layout.sections.map { it.icon })
    }

    @Test
    fun noSectionsOrNoneWithServersGiveNoLayout() {
        assertNull(layout(sections = emptyList()))
        assertNull(layout(sections = listOf(SubscriptionSection(id = "x", title = "X", servers = listOf("Nowhere")))))
    }

    @Test
    fun aSectionWithoutServersIsLeftOut() {
        val empty = SubscriptionSection(id = "x", title = "X", servers = listOf("Nowhere"))

        assertEquals(listOf("yt"), layout(sections = listOf(empty, youtube))!!.sections.map { it.id })
    }

    @Test
    fun hiddenSectionsAreLeftOutAndTheirServersGoWhereElseTheyBelong() {
        val layout = layout(sections = listOf(youtube, gov), edits = SubscriptionSectionEdits(hidden = setOf("yt")))!!

        assertEquals(listOf(turkey, ytNl), layout.ungrouped)
        assertEquals(listOf("gov"), layout.sections.map { it.id })
    }

    @Test
    fun theUsersTitlesIconsOrderAndOwnSectionsApply() {
        val own = SubscriptionSection(id = "own-1", title = "Игры", icon = "games")
        val edits = SubscriptionSectionEdits(
            own = listOf(own),
            looks = mapOf("yt" to SubscriptionSectionLook(title = "Ютуб", icon = "🎬")),
            order = listOf("gov", "own-1"),
            moves = listOf(SubscriptionServerMove(serverId = 1, serverName = "Турция", sectionId = "own-1")),
        )

        val layout = layout(sections = listOf(youtube, gov), edits = edits)!!

        assertEquals(listOf("gov", "own-1", "yt"), layout.sections.map { it.id })
        assertEquals(listOf("ГосУслуги", "Игры", "Ютуб"), layout.sections.map { it.title })
        assertEquals("🎬", layout.sections[2].icon)
        assertEquals(listOf(false, true, false), layout.sections.map { it.own })
        assertEquals(listOf(turkey), layout.sections[1].servers)
        assertEquals(emptyList(), layout.ungrouped)
    }

    @Test
    fun aMovedServerIsOnlyInItsSectionOrInNone() {
        val edits = SubscriptionSectionEdits(
            moves = listOf(
                SubscriptionServerMove(serverId = 2, serverName = "YT Германия", sectionId = "gov"),
                SubscriptionServerMove(serverId = 4, serverName = "Москва", sectionId = ""),
            ),
        )

        val layout = layout(sections = listOf(youtube, gov), edits = edits)!!

        assertEquals(listOf(turkey, moscow), layout.ungrouped)
        assertEquals(listOf(ytNl), layout.sections[0].servers)
        assertEquals(listOf(ytDe), layout.sections[1].servers)
    }

    @Test
    fun aMoveFindsItsServerByNameWhenTheIdIsGoneAndIsIgnoredForAMissingSection() {
        val edits = SubscriptionSectionEdits(
            moves = listOf(
                // Id 99 is gone: the server called Турция is the one moved.
                SubscriptionServerMove(serverId = 99, serverName = "Турция", sectionId = "gov"),
                // Section "deleted" is gone: Москва stays where the provider put it.
                SubscriptionServerMove(serverId = 4, serverName = "Москва", sectionId = "deleted"),
            ),
        )

        val layout = layout(sections = listOf(gov), edits = edits)!!

        assertEquals(listOf(ytNl), layout.ungrouped)
        assertEquals(listOf(turkey, ytDe, moscow), layout.sections.single().servers)
    }

    @Test
    fun aSectionIsOpenAsLeftThisSessionElseAsSavedElseAsItsProviderSays() {
        val saved = SubscriptionSectionEdits(expanded = mapOf("yt" to true, "gov" to false))

        assertEquals(listOf(true, false), layout(sections = listOf(youtube, gov), edits = saved)!!.sections.map { it.expanded })
        assertEquals(
            listOf(false, false),
            layout(sections = listOf(youtube, gov), edits = saved, opened = mapOf("yt" to false))!!.sections.map { it.expanded },
        )
    }

    @Test
    fun openingByHandAndTheSelectedServerMarksItsSection() {
        val layout = layout(
            sections = listOf(youtube, gov),
            opened = mapOf("yt" to true, "gov" to false),
            selectedServerId = ytNl.id,
        )!!

        assertEquals(listOf(true, false), layout.sections.map { it.expanded })
        assertEquals(listOf(true, false), layout.sections.map { it.containsSelected })
    }

    @Test
    fun aSectionStandsAmongTheServersInNoSectionWhereTheUserPutIt() {
        val moves = listOf(SubscriptionServerMove(serverId = 4, serverName = "Москва", sectionId = ""))
        // Ungrouped: Турция, Москва. gov above both, yt between them.
        val edits = SubscriptionSectionEdits(
            order = listOf("yt", "gov"),
            serversAbove = mapOf("yt" to 1, "gov" to 0),
            moves = moves,
        )

        val layout = layout(sections = listOf(youtube, gov), edits = edits)!!

        assertEquals(listOf(turkey, moscow), layout.ungrouped)
        assertEquals(listOf("gov", "yt"), layout.sections.map { it.id })
        assertEquals(listOf(0, 1), layout.sections.map { it.serversAbove })
    }

    @Test
    fun aSectionWithoutAPlaceOrPastTheEndFollowsEveryServerInNoSection() {
        val edits = SubscriptionSectionEdits(serversAbove = mapOf("gov" to 9))

        val layout = layout(sections = listOf(youtube, gov), edits = edits)!!

        assertEquals(listOf(1, 1), layout.sections.map { it.serversAbove })
        assertEquals(listOf("yt", "gov"), layout.sections.map { it.id })
    }

    @Test
    fun whileSearchingEverySectionIsOpenAndAServerShowsOnce() {
        val layout = layout(sections = listOf(youtube, gov), searching = true)!!

        assertEquals(listOf(true, true), layout.sections.map { it.expanded })
        assertEquals(listOf(ytDe, ytNl), layout.sections[0].servers)
        assertEquals(listOf(moscow), layout.sections[1].servers)
    }

    private fun layout(
        sections: List<SubscriptionSection>,
        edits: SubscriptionSectionEdits = SubscriptionSectionEdits(),
        searching: Boolean = false,
        opened: Map<String, Boolean> = emptyMap(),
        selectedServerId: String? = null,
    ) = layoutProxyHomeServerSections(
        servers = servers,
        sections = sections,
        edits = edits,
        searching = searching,
        expandedSectionIds = opened,
        selectedServerId = selectedServerId,
    )

    private fun server(id: Int, title: String) = ProxyServerSummary(
        id = id.toString(),
        title = title,
        address = "h$id.example.test:443",
        protocol = "vless",
    )
}

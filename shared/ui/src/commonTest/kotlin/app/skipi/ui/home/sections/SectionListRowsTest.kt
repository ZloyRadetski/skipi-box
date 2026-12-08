// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home.sections

import app.skipi.app.home.ProxyHomeServerSection
import app.skipi.app.home.ProxyHomeServerSections
import app.skipi.app.home.ProxyServerSummary
import app.skipi.ui.home.ServerNeighbors
import kotlin.test.Test
import kotlin.test.assertEquals

class SectionListRowsTest {
    private fun server(id: String) = ProxyServerSummary(id = id, title = id, address = "", protocol = "vless")
    private fun section(id: String, expanded: Boolean, vararg servers: String, above: Int = Int.MAX_VALUE) = ProxyHomeServerSection(
        id = id, title = id, icon = "", servers = servers.map(::server), expanded = expanded, own = false, containsSelected = false,
        serversAbove = above,
    )

    @Test
    fun serversOutsideSectionsComeFirstThenEachHeaderWithTheServersOfOpenSections() {
        val rows = sectionListRows(
            ProxyHomeServerSections(
                ungrouped = listOf(server("a")),
                sections = listOf(section("open", true, "b", "c"), section("closed", false, "d"), section("again", true, "b")),
            ),
        )

        assertEquals(
            listOf("server-a", "section-open", "section-open-server-b", "section-open-server-c", "section-closed", "section-again", "section-again-server-b"),
            rows.map(SectionListRow::key),
        )
    }

    private val placed = ProxyHomeServerSections(
        ungrouped = listOf(server("a"), server("b"), server("c")),
        sections = listOf(section("top", true, "x", above = 0), section("mid", false, "y", above = 2), section("end", true, "z", above = 3)),
    )

    @Test
    fun aSectionStandsAfterAsManyServersInNoSectionAsItsPlaceSays() {
        assertEquals(
            listOf(
                "section-top", "section-top-server-x",
                "server-a", "server-b",
                "section-mid",
                "server-c",
                "section-end", "section-end-server-z",
            ),
            sectionListRows(placed).map(SectionListRow::key),
        )
    }

    @Test
    fun whileASectionIsDraggedEverySectionShowsClosed() {
        val keys = sectionDragKeys(placed)

        assertEquals(listOf("section-top", "server-a", "server-b", "section-mid", "server-c", "section-end"), keys)
        val rows = sectionDragRows(keys, placed)
        assertEquals(keys, rows.map(SectionListRow::key))
        assertEquals(listOf(false, false, false), rows.filterIsInstance<SectionListRow.Header>().map { it.section.expanded })
    }

    @Test
    fun aDroppedSectionTakesThePlaceItWasDroppedAtAndOneAfterEveryServerGoesToTheEnd() {
        val dropped = listOf("server-a", "section-end", "server-b", "server-c", "section-top", "section-mid")

        assertEquals(listOf("end" to 1, "top" to null, "mid" to null), sectionArrangement(dropped, placed))
    }

    @Test
    fun aDroppedArrangementShowsAtOnceWithOpenSectionsStillOpen() {
        val arranged = arrangedSections(placed, listOf("end" to 1, "top" to null, "mid" to null))

        assertEquals(
            listOf(
                "server-a",
                "section-end", "section-end-server-z",
                "server-b", "server-c",
                "section-top", "section-top-server-x",
                "section-mid",
            ),
            sectionListRows(arranged).map(SectionListRow::key),
        )
    }

    @Test
    fun aSectionsHeaderAndServersFormOneBlockThatEndsAtItsLastServer() {
        val rows = sectionListRows(placed)

        assertEquals(
            listOf(
                SectionBlockPart.Top, SectionBlockPart.Bottom, // top, open with x
                SectionBlockPart.None, SectionBlockPart.None, // a, b
                SectionBlockPart.Single, // mid, closed
                SectionBlockPart.None, // c
                SectionBlockPart.Top, SectionBlockPart.Bottom, // end, open with z
            ),
            rows.indices.map { sectionBlockPart(rows, it) },
        )
    }

    @Test
    fun serversBetweenAnOpenHeaderAndItsLastServerAreTheMiddleOfTheBlock() {
        val rows = sectionListRows(ProxyHomeServerSections(ungrouped = emptyList(), sections = listOf(section("s", true, "a", "b", "c"))))

        assertEquals(
            listOf(SectionBlockPart.Top, SectionBlockPart.Middle, SectionBlockPart.Middle, SectionBlockPart.Bottom),
            rows.indices.map { sectionBlockPart(rows, it) },
        )
    }

    @Test
    fun aServersNeighboursAreTheServersNextToItInItsOwnPartOfTheList() {
        val layout = ProxyHomeServerSections(
            ungrouped = listOf(server("a"), server("b")),
            sections = listOf(section("s", true, "x", "y", "z", above = 1)),
        )

        assertEquals(ServerNeighbors(above = null, below = "b"), serverNeighbors(layout, SectionListRow.Server(server("a"), null)))
        assertEquals(ServerNeighbors(above = "a", below = null), serverNeighbors(layout, SectionListRow.Server(server("b"), null)))
        assertEquals(ServerNeighbors(above = "x", below = "z"), serverNeighbors(layout, SectionListRow.Server(server("y"), "s")))
        assertEquals(ServerNeighbors(above = "y", below = null), serverNeighbors(layout, SectionListRow.Server(server("z"), "s")))
    }

    @Test
    fun aServerDoesNotTradePlacesAcrossThePinnedLine() {
        val pinned = server("p").copy(pinned = true)
        val layout = ProxyHomeServerSections(ungrouped = listOf(pinned, server("a")), sections = emptyList())

        assertEquals(ServerNeighbors(above = null, below = null), serverNeighbors(layout, SectionListRow.Server(server("a"), null)))
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A second quick back gesture arrives while the page under the closed one is still sliding in. The navigation library
 * handles it itself then, so it has to ask the page that is now on top.
 */
class BackGuardsTest {
    private val guards = BackGuards()
    private val events = mutableListOf<String>()
    private val pop: () -> Unit = { events += "pop" }

    @Test
    fun theTopPagesOwnBackRunsInsteadOfClosingIt() {
        guards.add("editor") { events += "ask" }

        guards.back("editor", pop)

        assertEquals(listOf("ask"), events)
    }

    @Test
    fun aPageWithoutItsOwnBackIsClosed() {
        guards.add("editor") { events += "ask" }

        guards.back("section", pop)

        assertEquals(listOf("pop"), events)
    }

    @Test
    fun theHandlerRegisteredLastWinsAndLeavingRestoresThePrevious() {
        guards.add("editor") { events += "first" }
        val remove = guards.add("editor") { events += "second" }

        guards.back("editor", pop)
        remove()
        guards.back("editor", pop)

        assertEquals(listOf("second", "first"), events)
    }

    @Test
    fun aClosedPageIsNoLongerAsked() {
        val remove = guards.add("editor") { events += "ask" }
        remove()

        guards.back("editor", pop)

        assertEquals(listOf("pop"), events)
    }
}

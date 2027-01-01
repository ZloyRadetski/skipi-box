// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecentMemberTest {
    @Test
    fun twoServersSharingTheConnectionsDoNotMakeTheNameFlicker() {
        val member = RecentMember(window = 4)
        assertNull(member.name)
        listOf("A", "B", "B", "A", "B", "B").forEach { member.record(it); assertEquals("A", member.name) }
    }

    @Test
    fun aServerThatGetsNoMoreConnectionsIsReplaced() {
        val member = RecentMember(window = 3)
        member.record("A")
        member.record("B")
        member.record("B")
        assertEquals("A", member.name)
        member.record("B")
        assertEquals("B", member.name)
        member.clear()
        assertNull(member.name)
    }
}

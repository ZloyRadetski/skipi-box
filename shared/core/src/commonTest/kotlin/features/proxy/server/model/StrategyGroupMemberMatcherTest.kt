// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StrategyGroupMemberMatcherTest {
    private data class Candidate(
        override val id: Int,
        override val groupId: Int? = null,
        override val remarks: String = "",
        override val strategyGroup: StrategyGroup? = null,
    ) : StrategyGroupMemberCandidate

    @Test
    fun containsPickedMembers() {
        val group = StrategyGroup(proxyServerIds = listOf(10, 20))
        val candidates = listOf(
            Candidate(id = 10, remarks = "Server 10"),
            Candidate(id = 20, remarks = "Server 20"),
            Candidate(id = 30, remarks = "Server 30"),
        )

        assertTrue(group.containsMember(10, candidates))
        assertTrue(group.containsMember(20, candidates))
        assertFalse(group.containsMember(30, candidates))
    }

    @Test
    fun containsFilterMatchesWithinTheSourceGroup() {
        val group = StrategyGroup(subscriptionGroupId = 1, filter = "Germany|Netherlands")
        val candidates = listOf(
            Candidate(id = 1, groupId = 1, remarks = "🇩🇪 Germany - 01"),
            Candidate(id = 2, groupId = 1, remarks = "🇳🇱 Netherlands - 01"),
            Candidate(id = 3, groupId = 1, remarks = "🇺🇸 USA - 01"),
            Candidate(id = 4, groupId = 2, remarks = "🇩🇪 Germany - 02 (Other Group)"),
        )

        assertTrue(group.containsMember(1, candidates))
        assertTrue(group.containsMember(2, candidates))
        assertFalse(group.containsMember(3, candidates))
        assertFalse(group.containsMember(4, candidates))
    }

    @Test
    fun containsMembersOfAPickedGroupAndSurvivesACycle() {
        val inner = StrategyGroup(proxyServerIds = listOf(1, 30))
        val outer = StrategyGroup(proxyServerIds = listOf(2))
        val candidates = listOf(
            Candidate(id = 1, strategyGroup = outer),
            Candidate(id = 2, strategyGroup = inner),
            Candidate(id = 30),
            Candidate(id = 40),
        )

        assertTrue(outer.containsMember(30, candidates))
        assertFalse(outer.containsMember(40, candidates))
    }

    @Test
    fun anInvalidRegexIsLookedForAsCaseSensitiveText() {
        val matcher = StrategyGroupMemberMatcher(StrategyGroup(filter = "(Fast"))

        assertTrue(matcher.matchesFilter(1) { "Node (Fast)" })
        assertFalse(matcher.matchesFilter(1) { "Node (fast)" })
    }

    @Test
    fun theNameIsReadOnlyForServersTheFilterLooksAt() {
        var reads = 0
        val matcher = StrategyGroupMemberMatcher(StrategyGroup(filter = "a", filterGroupIds = listOf(1)))

        assertFalse(matcher.matchesFilter(2) { reads++; "a" })
        assertFalse(StrategyGroupMemberMatcher(StrategyGroup()).matchesFilter(1) { reads++; "a" })
        assertEquals(0, reads)
        assertTrue(matcher.matchesFilter(1) { reads++; "a" })
        assertEquals(1, reads)
    }
}

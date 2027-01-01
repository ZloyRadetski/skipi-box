// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import kotlin.test.Test
import kotlin.test.assertEquals

class OutboundLabelsTest {
    private val labels = OutboundLabels(
        serverNames = mapOf(1 to "Selected", 20 to "Frankfurt", 100 to "Auto"),
        selectedName = "Selected",
    )

    @Test
    fun theSelectedServerAndTheFixedOutboundsKeepTheirTags() {
        assertEquals("proxy", labels.label("proxy"))
        assertEquals("direct", labels.label("direct"))
        assertEquals("block", labels.label("block"))
    }

    @Test
    fun anotherServerIsNamedByItsRemarks() {
        assertEquals("Frankfurt", labels.label("20"))
    }

    @Test
    fun aBalancerMemberReadsGroupDashServer() {
        assertEquals("Auto - Frankfurt", labels.label("100-policy-20"))
    }

    @Test
    fun theMemberOfTheSelectedBalancerNamesTheSelectedGroup() {
        assertEquals("Selected - Frankfurt", labels.label("proxy-policy-20"))
    }

    @Test
    fun aMemberTheSelectedServersProviderNamedReadsServerDashMember() {
        val named = labels.copy(memberNames = mapOf("auto_a_0" to "Helsinki"))
        assertEquals("Selected - Helsinki", named.label("auto_a_0"))
        assertEquals("auto_b_1", named.label("auto_b_1"))
    }

    @Test
    fun onlyTheSelectedServersMembersCountAsItsMembers() {
        val named = labels.copy(memberNames = mapOf("auto_a_0" to "Helsinki"))
        assertEquals("Frankfurt", named.selectedMember("proxy-policy-20"))
        assertEquals("Helsinki", named.selectedMember("auto_a_0"))
        listOf("proxy", "direct", "100-policy-20", "proxy-policy-9", "20").forEach { tag -> assertEquals(null, named.selectedMember(tag)) }
    }

    @Test
    fun anUnknownTagStaysAsCoreReportedIt() {
        assertEquals("77", labels.label("77"))
        assertEquals("100-policy-9", labels.label("100-policy-9"))
        assertEquals("default", labels.label("default"))
    }

    @Test
    fun aShadowrocketGroupIsNamedByItsName() {
        assertEquals("Fast", labels.label("shadowrocket-group:Fast"))
        assertEquals("Fast - Frankfurt", labels.label("shadowrocket-group:Fast-policy-20"))
        assertEquals("Auto-Select - Frankfurt", labels.label("shadowrocket-group:Auto-Select-policy-20"))
        assertEquals("shadowrocket-group:Fast-policy-9", labels.label("shadowrocket-group:Fast-policy-9"))
    }
}

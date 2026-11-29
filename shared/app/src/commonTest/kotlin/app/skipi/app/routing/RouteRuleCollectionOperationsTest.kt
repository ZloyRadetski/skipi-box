// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.routing

import features.routing.model.RouteRule
import kotlin.test.Test
import kotlin.test.assertEquals

class RouteRuleCollectionOperationsTest {
    @Test
    fun upsertReplacesInPlaceAndAllocatesIdsWithoutReordering() {
        val rules = listOf(RouteRule(id = 2, remarks = "First"), RouteRule(id = 8, remarks = "Second"))

        val replaced = upsertRouteRule(rules, nextRouteRuleId = 9, rule = RouteRule(id = 8, remarks = "Edited"))
        assertEquals(listOf("First", "Edited"), replaced.rules.map(RouteRule::remarks))
        assertEquals(9, replaced.nextRouteRuleId)

        val added = upsertRouteRule(replaced.rules, replaced.nextRouteRuleId, RouteRule(id = 12, remarks = "Third"))
        assertEquals(listOf(2, 8, 12), added.rules.map(RouteRule::id))
        assertEquals(13, added.nextRouteRuleId)
    }
}

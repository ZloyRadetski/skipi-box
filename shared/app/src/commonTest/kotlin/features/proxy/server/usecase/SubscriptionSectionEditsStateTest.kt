// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase

import app.AppState
import app.SubscriptionGroupState
import features.subscription.SubscriptionSectionEdits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class SubscriptionSectionEditsStateTest {
    private fun group(id: Int) = SubscriptionGroupState(id = id, name = "G$id", url = "", userAgent = "", updateInterval = "", enabled = true)

    @Test
    fun theEditsGoToTheirGroupOnly() {
        val edits = SubscriptionSectionEdits(hidden = setOf("yt"))
        val state = AppState(subscriptionGroups = listOf(group(1), group(2)))

        val next = state.withSubscriptionSectionEdits(groupId = 2, edits = edits)

        assertEquals(SubscriptionSectionEdits(), next.subscriptionGroups[0].sectionEdits)
        assertEquals(edits, next.subscriptionGroups[1].sectionEdits)
        assertSame(state, state.withSubscriptionSectionEdits(groupId = 9, edits = edits))
    }
}

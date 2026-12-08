// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase

import app.AppState
import app.SubscriptionGroupState
import features.proxy.server.model.VLESS
import features.subscription.SubscriptionMetadata
import features.subscription.SubscriptionSection
import features.subscription.SubscriptionSectionEdits
import features.subscription.SubscriptionServerMove
import kotlin.test.Test
import kotlin.test.assertEquals

class SubscriptionSectionsStateRefreshTest {
    private val stored = listOf(SubscriptionSection(id = "old", title = "Old"))
    private val sent = listOf(SubscriptionSection(id = "yt", title = "YouTube", servers = listOf("YT *")))
    private val edits = SubscriptionSectionEdits(moves = listOf(SubscriptionServerMove(1, "YT DE", "")))

    @Test
    fun oneRefreshStoresTheSentSectionsAndKeepsTheUsersEdits() {
        val state = state(group(1), group(2))

        val refreshed = state.withUpdatedSubscriptionServers(listOf(update(state, 1, sent)), updatedAtMillis = 5)

        assertEquals(sent, refreshed.group(1).sections)
        assertEquals(edits, refreshed.group(1).sectionEdits)
        assertEquals(stored, refreshed.group(2).sections)
    }

    @Test
    fun aBatchRefreshStoresTheSentSectionsAndKeepsThemWhenNoneAreSent() {
        val state = state(group(1), group(2))

        val refreshed = state.withUpdatedSubscriptionServers(
            listOf(update(state, 1, sent), update(state, 2, sections = null)),
            updatedAtMillis = 5,
        )

        assertEquals(sent, refreshed.group(1).sections)
        assertEquals(stored, refreshed.group(2).sections)
        assertEquals(edits, refreshed.group(2).sectionEdits)
    }

    private fun group(id: Int) = SubscriptionGroupState(
        id = id,
        name = "Sub $id",
        url = "https://example.test/$id",
        userAgent = "",
        updateInterval = "",
        enabled = true,
        sections = stored,
        sectionEdits = edits,
    )

    private fun state(vararg groups: SubscriptionGroupState) = AppState(subscriptionGroups = groups.toList())

    private fun update(state: AppState, groupId: Int, sections: List<SubscriptionSection>?) = ProxyServerListSubscriptionUpdate(
        groupId = groupId,
        sourceIdentity = state.group(groupId).subscriptionFetchIdentity(),
        urlCount = 1,
        servers = listOf(VLESS(remarks = "YT DE $groupId", id = "uuid-$groupId", server = "h$groupId.example.test", port = "443")),
        metadata = SubscriptionMetadata(sections = sections),
    )

    private fun AppState.group(id: Int) = subscriptionGroups.single { it.id == id }
}

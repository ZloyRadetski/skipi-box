// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase

import app.AppState
import app.SubscriptionGroupState
import data.repository.toAndroidGroup
import data.repository.toSubscriptionRecord
import features.proxy.server.model.VLESS
import features.subscription.SubscriptionMetadata
import kotlin.test.Test
import kotlin.test.assertEquals

class SubscriptionAddressStateRefreshTest {
    @Test
    fun aRefreshThatMovedTheSubscriptionStoresItsNewAddressAndTheFallback() {
        val state = AppState(subscriptionGroups = listOf(group(1), group(2)))
        val update = ProxyServerListSubscriptionUpdate(
            groupId = 1,
            sourceIdentity = state.subscriptionGroups.first().subscriptionFetchIdentity(),
            urlCount = 1,
            servers = listOf(VLESS(remarks = "DE", id = "uuid", server = "h.example.test", port = "443")),
            metadata = SubscriptionMetadata(
                fallbackUrl = "https://backup.example.net/1",
                movedToUrl = "https://example.com/sub/1",
            ),
        )

        val refreshed = state.withUpdatedSubscriptionServers(listOf(update), updatedAtMillis = 5)

        assertEquals("https://example.com/sub/1", refreshed.subscriptionGroups[0].url)
        assertEquals("https://backup.example.net/1", refreshed.subscriptionGroups[0].fallbackUrl)
        assertEquals("https://sub.example.com/sub/2", refreshed.subscriptionGroups[1].url)
        assertEquals("", refreshed.subscriptionGroups[1].fallbackUrl)
    }

    @Test
    fun theFallbackGoesIntoTheSharedRecordAndBack() {
        val group = group(1).copy(fallbackUrl = "https://backup.example.net/1")

        val record = group.toSubscriptionRecord()

        assertEquals("https://backup.example.net/1", record.metadata?.fallbackUrl)
        assertEquals("https://backup.example.net/1", record.toAndroidGroup(existing = null).fallbackUrl)
        assertEquals(null, group(1).toSubscriptionRecord().metadata?.fallbackUrl)
    }

    private fun group(id: Int) = SubscriptionGroupState(
        id = id,
        name = "Sub $id",
        url = "https://sub.example.com/sub/$id",
        userAgent = "",
        updateInterval = "",
        enabled = true,
    )
}

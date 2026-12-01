// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.AppState
import app.SubscriptionGroupState
import app.skipi.app.store.InMemoryAppStateStore
import data.repository.toSubscriptionRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Android storage of subscriptions: rows live inside the application state. */
class AppStateSubscriptionRepositoryTest {
    private val group = SubscriptionGroupState(
        id = 7,
        name = "Provider",
        url = "https://example.com/sub",
        userAgent = "agent",
        updateInterval = "",
        enabled = true,
    )
    private val initial = AppState(subscriptionGroups = listOf(group), nextSubscriptionGroupId = 9)

    @Test
    fun theCatalogueFollowsTheStateAndEditsAreWrittenIntoIt() = runTest {
        val store = InMemoryAppStateStore(initial)
        val repository = appStateSubscriptionRepository(store, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))

        repository.upsert(group.toSubscriptionRecord().copy(title = "Renamed"))

        assertEquals("Renamed", store.currentState.subscriptionGroups.single().name)
        assertEquals(9, store.currentState.nextSubscriptionGroupId)
        assertEquals(listOf("Renamed"), repository.subscriptions.value.map { it.title })

        store.update { it.copy(subscriptionGroups = emptyList()) }
        assertEquals(emptyList(), repository.catalog.value.subscriptions)
    }

    @Test
    fun removingAnUnknownSubscriptionChangesNothing() = runTest {
        val store = InMemoryAppStateStore(initial)
        val repository = appStateSubscriptionRepository(store, backgroundScope)

        repository.remove(100)

        assertEquals(initial, store.currentState)
    }

    @Test
    fun removingASubscriptionRemovesItsRow() = runTest {
        val store = InMemoryAppStateStore(initial)
        val repository = appStateSubscriptionRepository(store, backgroundScope)

        repository.remove(7)

        assertEquals(emptyList(), store.currentState.subscriptionGroups)
        assertEquals(9, store.currentState.nextSubscriptionGroupId)
    }

    @Test
    fun refreshWithoutAHostRefreshFails() = runTest {
        val repository = appStateSubscriptionRepository(InMemoryAppStateStore(initial), backgroundScope)

        assertTrue(repository.refresh(7).isFailure)
    }
}

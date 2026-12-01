// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.skipi.app.model.SubscriptionCatalog
import app.skipi.app.model.SubscriptionRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The subscription catalogue rules both hosts share; storage only reads and writes. */
class CatalogSubscriptionRepositoryTest {
    private class MemoryStorage(initial: SubscriptionCatalog) : SubscriptionCatalogStorage {
        val state = MutableStateFlow(initial)
        val rows = MutableStateFlow(initial.subscriptions)
        override val catalog: StateFlow<SubscriptionCatalog> = state
        override val subscriptions: StateFlow<List<SubscriptionRecord>> = rows
        override fun update(transform: (SubscriptionCatalog) -> SubscriptionCatalog) {
            state.value = transform(state.value)
            rows.value = state.value.subscriptions
        }
    }

    private fun record(id: Int, title: String = "S$id") = SubscriptionRecord(
        id = id,
        title = title,
        url = "https://example.com/$id",
        userAgent = "agent",
        updateInterval = "",
        hwid = "",
        ageSecretKey = "",
        updateViaProxy = false,
        autoOverrideRules = false,
        builtIn = false,
        notifyOnExpiry = false,
        customExpiryReminders = null,
    )

    private val initial = SubscriptionCatalog(listOf(record(1)), nextSubscriptionId = 5)
    private val storage = MemoryStorage(initial)
    private val removed = mutableListOf<Int>()
    private var refreshed: Result<SubscriptionRecord> = Result.failure(IllegalStateException("not set"))
    private val repository = CatalogSubscriptionRepository(
        storage = storage,
        removeSubscription = { removed += it },
        refreshSubscription = { refreshed },
    )

    @Test
    fun theIdCounterNeverGoesBackAndStaysAboveEveryRow() = runTest {
        repository.updateCatalog { it.copy(nextSubscriptionId = 2) }
        assertEquals(5, storage.state.value.nextSubscriptionId)

        repository.upsert(record(9))
        assertEquals(10, storage.state.value.nextSubscriptionId)
        assertEquals(listOf(1, 9), repository.subscriptions.value.map { it.id })

        repository.updateCatalog { it.copy(subscriptions = emptyList()) }
        assertEquals(10, storage.state.value.nextSubscriptionId)
    }

    @Test
    fun anInvalidCatalogueIsNotStored() = runTest {
        listOf<(SubscriptionCatalog) -> SubscriptionCatalog>(
            { it.copy(subscriptions = listOf(record(0))) },
            { it.copy(subscriptions = listOf(record(2), record(2))) },
            { it.copy(nextSubscriptionId = 0) },
        ).forEach { transform ->
            assertFailsWith<IllegalArgumentException> { repository.updateCatalog(transform) }
            assertEquals(initial, storage.state.value)
        }
    }

    @Test
    fun removalIsTheHostsOperation() = runTest {
        repository.remove(1)

        assertEquals(listOf(1), removed)
        assertEquals(initial, storage.state.value)
    }

    @Test
    fun aRefreshedRowReplacesTheStoredOne() = runTest {
        refreshed = Result.success(record(1, "Fresh"))

        assertEquals("Fresh", repository.refresh(1).getOrThrow().title)
        assertEquals("Fresh", storage.state.value.subscriptions.single().title)
    }

    @Test
    fun aRefreshThatFailsOrAnswersForAnotherRowStoresNothing() = runTest {
        refreshed = Result.failure(IllegalStateException("offline"))
        assertEquals("offline", repository.refresh(1).exceptionOrNull()?.message)

        refreshed = Result.success(record(2))
        assertTrue(repository.refresh(1).isFailure)

        refreshed = Result.success(record(1).copy(id = 1, title = "x"))
        assertEquals(initial.subscriptions.size, storage.state.value.subscriptions.size)
    }

    @Test
    fun aStorageFailureDuringRefreshIsReturnedButCancellationPasses() = runTest {
        var failure: Exception = IllegalStateException("disk full")
        val failing = CatalogSubscriptionRepository(
            storage = object : SubscriptionCatalogStorage by storage {
                override fun update(transform: (SubscriptionCatalog) -> SubscriptionCatalog): Unit = throw failure
            },
            removeSubscription = {},
            refreshSubscription = { Result.success(record(1, "Fresh")) },
        )

        assertEquals("disk full", failing.refresh(1).exceptionOrNull()?.message)
        failure = CancellationException("stop")
        assertFailsWith<CancellationException> { failing.refresh(1) }
    }
}

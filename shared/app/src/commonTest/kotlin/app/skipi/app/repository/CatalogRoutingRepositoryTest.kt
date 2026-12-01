// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.skipi.app.model.RoutingConfigRecord
import features.routing.model.RouteRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The routing rules both hosts share; storage only reads and writes. */
class CatalogRoutingRepositoryTest {
    private class MemoryStorage(initial: RoutingCatalog) : RoutingStorage {
        var stored = initial
        private val mutableState = MutableStateFlow(initial.config)
        override val state: StateFlow<RoutingConfigRecord> = mutableState
        override fun update(transform: (RoutingCatalog) -> RoutingCatalog) {
            stored = transform(stored)
            mutableState.value = stored.config
        }
    }

    private val initial = RoutingCatalog(
        config = RoutingConfigRecord(domainStrategy = 1, defaultOutboundTag = "proxy", rules = listOf(RouteRule(id = 2))),
        nextRuleId = 5,
    )
    private val storage = MemoryStorage(initial)
    private val repository = CatalogRoutingRepository(storage)

    @Test
    fun theWholeRecordIsStored() = runTest {
        val requested = RoutingConfigRecord(
            domainStrategy = 2,
            defaultOutboundTag = "direct",
            rules = listOf(RouteRule(id = 3, remarks = "Third"), RouteRule(id = 2)),
        )

        repository.update { requested }

        assertEquals(requested, storage.stored.config)
        assertEquals(requested, repository.state.value)
    }

    @Test
    fun theRuleIdCounterNeverGoesBackAndStaysAboveEveryRule() = runTest {
        repository.update { it.copy(rules = emptyList()) }
        assertEquals(5, storage.stored.nextRuleId)

        repository.update { it.copy(rules = listOf(RouteRule(id = 9))) }
        assertEquals(10, storage.stored.nextRuleId)

        repository.update { it.copy(rules = listOf(RouteRule(id = 1))) }
        assertEquals(10, storage.stored.nextRuleId)
    }

    @Test
    fun aFailedChangeStoresNothing() = runTest {
        assertFailsWith<IllegalStateException> { repository.update { error("rejected") } }

        assertEquals(initial, storage.stored)
    }
}

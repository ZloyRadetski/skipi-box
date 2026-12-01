// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.AppState
import app.skipi.app.store.InMemoryAppStateStore
import data.repository.toRoutingConfigRecord
import features.routing.model.RouteRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Android storage of routing: its four fields live inside the application state. */
class AppStateRoutingRepositoryTest {
    private val initial = AppState(
        routeDomainStrategy = 1,
        defaultRouteOutboundTag = "proxy",
        routeRules = listOf(RouteRule(id = 2)),
        nextRouteRuleId = 7,
    )

    @Test
    fun editsAreWrittenIntoTheStateAndNothingElseChanges() = runTest {
        val store = InMemoryAppStateStore(initial)
        val repository = appStateRoutingRepository(store, backgroundScope)

        repository.update { it.copy(domainStrategy = 2, defaultOutboundTag = "direct", rules = listOf(RouteRule(id = 8))) }

        assertEquals(
            initial.copy(
                routeDomainStrategy = 2,
                defaultRouteOutboundTag = "direct",
                routeRules = listOf(RouteRule(id = 8)),
                nextRouteRuleId = 9,
            ),
            store.currentState,
        )
    }

    @Test
    fun theRecordFollowsTheState() = runTest {
        val store = InMemoryAppStateStore(initial)
        val repository = appStateRoutingRepository(
            store,
            CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
        )
        assertEquals(initial.toRoutingConfigRecord(), repository.state.value)

        store.update { it.copy(routeRules = emptyList()) }

        assertEquals(emptyList(), repository.state.value.rules)
    }
}

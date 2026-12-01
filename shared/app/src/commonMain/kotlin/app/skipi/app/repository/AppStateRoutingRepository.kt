// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.AppState
import app.skipi.app.model.RoutingConfigRecord
import app.skipi.app.store.AppStateStore
import data.repository.toRoutingConfigRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Routing kept inside [AppState], as Android stores it. [scope] keeps the flow current. */
fun appStateRoutingRepository(
    store: AppStateStore,
    scope: CoroutineScope,
): RoutingRepository = CatalogRoutingRepository(AppStateRoutingStorage(store, scope))

private class AppStateRoutingStorage(
    private val store: AppStateStore,
    scope: CoroutineScope,
) : RoutingStorage {
    override val state: StateFlow<RoutingConfigRecord> = store.state
        .map(AppState::toRoutingConfigRecord)
        .stateIn(scope, SharingStarted.Eagerly, store.currentState.toRoutingConfigRecord())

    override fun update(transform: (RoutingCatalog) -> RoutingCatalog) {
        store.update { state ->
            val updated = transform(RoutingCatalog(state.toRoutingConfigRecord(), state.nextRouteRuleId))
            state.copy(
                routeDomainStrategy = updated.config.domainStrategy,
                defaultRouteOutboundTag = updated.config.defaultOutboundTag,
                routeRules = updated.config.rules,
                nextRouteRuleId = updated.nextRuleId,
            )
        }
    }
}

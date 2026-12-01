// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.AppState
import app.skipi.app.model.TrafficConfigRecord
import app.skipi.app.store.AppStateStore
import data.repository.toTrafficConfigRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Traffic profiles kept inside [AppState], as Android stores them. [scope] keeps the flow current. */
fun appStateTrafficConfigRepository(
    store: AppStateStore,
    scope: CoroutineScope,
    reconcileProxyGroups: suspend () -> Unit,
): TrafficConfigRepository =
    CatalogTrafficConfigRepository(AppStateTrafficConfigStorage(store, scope), reconcileProxyGroups)

private class AppStateTrafficConfigStorage(
    private val store: AppStateStore,
    scope: CoroutineScope,
) : TrafficConfigStorage {
    override val configs: StateFlow<List<TrafficConfigRecord>> = store.state
        .map { it.toTrafficConfigRecords() }
        .stateIn(scope, SharingStarted.Eagerly, store.currentState.toTrafficConfigRecords())

    override fun update(transform: (TrafficConfigCatalog) -> TrafficConfigCatalog) {
        store.update { state ->
            val current = TrafficConfigCatalog(state.trafficConfigs, state.nextTrafficConfigId, state.activeTrafficConfigId)
            val updated = transform(current)
            if (updated == current) {
                state
            } else {
                state.copy(
                    trafficConfigs = updated.profiles,
                    nextTrafficConfigId = updated.nextId,
                    activeTrafficConfigId = updated.activeId,
                )
            }
        }
    }
}

private fun AppState.toTrafficConfigRecords() = trafficConfigs.map { it.toTrafficConfigRecord() }

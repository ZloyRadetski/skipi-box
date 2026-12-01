// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.AppState
import app.skipi.app.model.SubscriptionCatalog
import app.skipi.app.model.SubscriptionRecord
import app.skipi.app.store.AppStateStore
import app.skipi.app.subscription.SubscriptionCatalogOperations
import data.repository.toAndroidGroup
import data.repository.toProxyServerCatalog
import data.repository.toSubscriptionCatalog
import data.repository.withProxyServerCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Subscriptions kept inside [AppState], as Android stores them. [scope] keeps the flows current.
 * A removal takes the subscription's servers with it in the same change.
 */
fun appStateSubscriptionRepository(
    store: AppStateStore,
    scope: CoroutineScope,
    refresh: (suspend (Int) -> Result<SubscriptionRecord>)? = null,
): SubscriptionRepository = CatalogSubscriptionRepository(
    storage = AppStateSubscriptionStorage(store, scope),
    removeSubscription = { subscriptionId -> store.update { it.withoutSubscription(subscriptionId) } },
    refreshSubscription = refresh
        ?: { Result.failure(UnsupportedOperationException("Subscription refresh is not wired")) },
)

private class AppStateSubscriptionStorage(
    private val store: AppStateStore,
    scope: CoroutineScope,
) : SubscriptionCatalogStorage {
    override val catalog: StateFlow<SubscriptionCatalog> = store.state
        .map(AppState::toSubscriptionCatalog)
        .stateIn(scope, SharingStarted.Eagerly, store.currentState.toSubscriptionCatalog())

    override val subscriptions: StateFlow<List<SubscriptionRecord>> = catalog
        .map { it.subscriptions }
        .stateIn(scope, SharingStarted.Eagerly, catalog.value.subscriptions)

    override fun update(transform: (SubscriptionCatalog) -> SubscriptionCatalog) {
        store.update { state -> state.withSubscriptionCatalog(transform(state.toSubscriptionCatalog())) }
    }
}

private fun AppState.withSubscriptionCatalog(catalog: SubscriptionCatalog): AppState = copy(
    subscriptionGroups = catalog.subscriptions.map { record ->
        record.toAndroidGroup(subscriptionGroups.firstOrNull { it.id == record.id })
    },
    nextSubscriptionGroupId = catalog.nextSubscriptionId,
)

private fun AppState.withoutSubscription(subscriptionId: Int): AppState {
    val current = toSubscriptionCatalog()
    val result = SubscriptionCatalogOperations.remove(
        catalog = current,
        proxyCatalog = toProxyServerCatalog(),
        subscriptionId = subscriptionId,
    )
    if (result.catalog == current) return this
    return withProxyServerCatalog(result.proxyCatalog)
        .withSubscriptionCatalog(
            result.catalog.copy(
                nextSubscriptionId = maxOf(nextSubscriptionGroupId, result.catalog.nextSubscriptionId),
            ),
        )
        .copy(proxyRunning = if (result.shouldStopProxy) false else proxyRunning)
}

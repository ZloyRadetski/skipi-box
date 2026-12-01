// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.skipi.app.model.SubscriptionCatalog
import app.skipi.app.model.SubscriptionRecord
import app.skipi.app.subscription.SubscriptionCatalogOperations
import data.repository.saturatedIncrement
import kotlinx.coroutines.flow.StateFlow
import utils.runCatchingCancellable

/** Where a host keeps the subscription catalogue. */
interface SubscriptionCatalogStorage {
    val catalog: StateFlow<SubscriptionCatalog>

    /** The rows of [catalog]. */
    val subscriptions: StateFlow<List<SubscriptionRecord>>

    /**
     * Applies [transform] to the latest stored catalogue and stores the result as one change.
     * Nothing is stored when [transform] throws.
     */
    fun update(transform: (SubscriptionCatalog) -> SubscriptionCatalog)
}

/** The catalogue rules of every host; reading, writing and removal belong to the host. */
class CatalogSubscriptionRepository(
    private val storage: SubscriptionCatalogStorage,
    /** Removes a subscription together with what depends on it, such as its servers. */
    private val removeSubscription: suspend (Int) -> Unit,
    /** Fetches a subscription and returns its new row. */
    private val refreshSubscription: suspend (Int) -> Result<SubscriptionRecord>,
) : SubscriptionRepository {
    override val catalog: StateFlow<SubscriptionCatalog> get() = storage.catalog
    override val subscriptions: StateFlow<List<SubscriptionRecord>> get() = storage.subscriptions

    override suspend fun upsert(subscription: SubscriptionRecord) {
        updateCatalog { current -> SubscriptionCatalogOperations.upsert(current, subscription) }
    }

    override suspend fun updateCatalog(transform: (SubscriptionCatalog) -> SubscriptionCatalog) {
        storage.update { current -> checked(current, transform(current)) }
    }

    override suspend fun remove(subscriptionId: Int) = removeSubscription(subscriptionId)

    override suspend fun refresh(subscriptionId: Int): Result<SubscriptionRecord> {
        val refreshed = refreshSubscription(subscriptionId).getOrElse { return Result.failure(it) }
        if (refreshed.id != subscriptionId) {
            return Result.failure(
                IllegalArgumentException(
                    "Subscription refresh for ID $subscriptionId returned ID ${refreshed.id}",
                ),
            )
        }
        return runCatchingCancellable {
            upsert(refreshed)
            refreshed
        }
    }

    /** [requested] with the ID counter kept above [current]'s and every row's; invalid catalogues are rejected. */
    private fun checked(current: SubscriptionCatalog, requested: SubscriptionCatalog): SubscriptionCatalog {
        require(requested.subscriptions.all { it.id > 0 }) { "Subscription IDs must be positive" }
        require(requested.subscriptions.map { it.id }.distinct().size == requested.subscriptions.size) {
            "Subscription IDs must be unique"
        }
        require(requested.nextSubscriptionId > 0) { "Next subscription ID must be positive" }
        return requested.copy(
            nextSubscriptionId = maxOf(
                current.nextSubscriptionId,
                requested.nextSubscriptionId,
                requested.subscriptions.maxOfOrNull(SubscriptionRecord::id)?.saturatedIncrement() ?: 1,
            ),
        )
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.skipi.app.model.RoutingConfigRecord
import data.repository.saturatedIncrement
import features.routing.model.RouteRule
import kotlinx.coroutines.flow.StateFlow

/** The stored routing: the record and the ID the next new rule gets. */
data class RoutingCatalog(
    val config: RoutingConfigRecord,
    val nextRuleId: Int,
)

/** Where a host keeps the routing rules. */
interface RoutingStorage {
    val state: StateFlow<RoutingConfigRecord>

    /**
     * Applies [transform] to the latest stored routing and stores the result as one change.
     * Nothing is stored when [transform] throws.
     */
    fun update(transform: (RoutingCatalog) -> RoutingCatalog)
}

/** The routing rules of every host; reading and writing belong to the host. */
class CatalogRoutingRepository(
    private val storage: RoutingStorage,
) : RoutingRepository {
    override val state: StateFlow<RoutingConfigRecord> get() = storage.state

    /** Keeps the rule ID counter from going back and above every rule's ID. */
    override suspend fun update(transform: (RoutingConfigRecord) -> RoutingConfigRecord) {
        storage.update { current ->
            val updated = transform(current.config)
            RoutingCatalog(
                config = updated,
                nextRuleId = maxOf(
                    current.nextRuleId,
                    updated.rules.maxOfOrNull(RouteRule::id)?.saturatedIncrement() ?: 1,
                ),
            )
        }
    }
}

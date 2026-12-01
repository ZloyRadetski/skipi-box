// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.skipi.app.config.deleteTrafficConfigProfile
import app.skipi.app.config.updateTrafficConfigProfile
import app.skipi.app.model.TrafficConfigRecord
import data.repository.saturatedIncrement
import data.repository.toAndroidTrafficConfig
import features.config.TrafficConfigState
import kotlinx.coroutines.flow.StateFlow

/** The stored traffic profiles, the ID the next new one gets and the selected one (0 when none is). */
data class TrafficConfigCatalog(
    val profiles: List<TrafficConfigState>,
    val nextId: Int,
    val activeId: Int,
)

/** Where a host keeps the traffic profiles. */
interface TrafficConfigStorage {
    val configs: StateFlow<List<TrafficConfigRecord>>

    /**
     * Applies [transform] to the latest stored profiles and stores the result as one change.
     * Nothing is stored when [transform] throws.
     */
    fun update(transform: (TrafficConfigCatalog) -> TrafficConfigCatalog)
}

/** The traffic profile rules of every host; reading and writing belong to the host. */
class CatalogTrafficConfigRepository(
    private val storage: TrafficConfigStorage,
    /** Brings the proxy groups defined by the profiles up to date after a change. */
    private val reconcileProxyGroups: suspend () -> Unit,
) : TrafficConfigRepository {
    override val configs: StateFlow<List<TrafficConfigRecord>> get() = storage.configs

    /**
     * An existing profile keeps its place, and its settings are read again from a changed document. A new one is
     * added at the end with the Android defaults. The selection does not change.
     */
    override suspend fun upsert(config: TrafficConfigRecord) {
        require(config.enabled) { "Traffic profiles do not support disabling a profile" }
        require(config.id > 0) { "Traffic config ID must be positive" }
        storage.update { current ->
            val existing = current.profiles.firstOrNull { it.id == config.id }
            val next = config.toAndroidTrafficConfig(existing)
            current.copy(
                profiles = if (existing == null) {
                    current.profiles + next
                } else {
                    updateTrafficConfigProfile(current.profiles, config.id) { next }
                },
                nextId = maxOf(current.nextId, config.id.saturatedIncrement()),
            )
        }
        reconcileProxyGroups()
    }

    /** The last profile stays. When the selected one is removed, the first remaining one is selected. */
    override suspend fun remove(configId: Int) {
        storage.update { current ->
            val result = deleteTrafficConfigProfile(current.profiles, current.activeId, configId)
            current.copy(profiles = result.profiles, activeId = result.activeProfileId)
        }
        reconcileProxyGroups()
    }
}

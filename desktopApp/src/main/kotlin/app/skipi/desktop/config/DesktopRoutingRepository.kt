// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.model.RoutingConfigRecord
import app.skipi.app.repository.CatalogRoutingRepository
import app.skipi.app.repository.RoutingCatalog
import app.skipi.app.repository.RoutingRepository
import app.skipi.app.repository.RoutingStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Adapts the routing fields already persisted in Desktop settings.json. */
class DesktopRoutingRepository private constructor(
    private val storage: DesktopRoutingStorage,
) : RoutingRepository by CatalogRoutingRepository(storage) {
    constructor(
        initialSettings: DesktopAppSettings,
        readSettings: () -> DesktopAppSettings,
        saveSettings: (DesktopAppSettings) -> Result<Unit>,
        publishSettings: (DesktopAppSettings) -> Unit,
    ) : this(DesktopRoutingStorage(initialSettings, readSettings, saveSettings, publishSettings))

    /** Refreshes the shared routing snapshot after host settings change elsewhere. */
    fun refresh() = storage.refresh()
}

private class DesktopRoutingStorage(
    initialSettings: DesktopAppSettings,
    private val readSettings: () -> DesktopAppSettings,
    private val saveSettings: (DesktopAppSettings) -> Result<Unit>,
    private val publishSettings: (DesktopAppSettings) -> Unit,
) : RoutingStorage {
    private val lock = Any()
    private val mutableState = MutableStateFlow(initialSettings.toRoutingConfigRecord())
    override val state: StateFlow<RoutingConfigRecord> = mutableState.asStateFlow()

    fun refresh() {
        synchronized(lock) {
            mutableState.value = readSettings().toRoutingConfigRecord()
        }
    }

    override fun update(transform: (RoutingCatalog) -> RoutingCatalog) {
        synchronized(lock) {
            val current = readSettings()
            val updated = transform(RoutingCatalog(current.toRoutingConfigRecord(), current.nextRouteRuleId))
            val next = current.copy(
                routeDomainStrategy = updated.config.domainStrategy,
                defaultRouteOutboundTag = updated.config.defaultOutboundTag,
                routeRules = updated.config.rules,
                nextRouteRuleId = updated.nextRuleId,
            )

            saveSettings(next).getOrThrow()
            publishSettings(next)
            mutableState.value = next.toRoutingConfigRecord()
        }
    }
}

internal fun DesktopAppSettings.toRoutingConfigRecord() = RoutingConfigRecord(
    domainStrategy = routeDomainStrategy,
    defaultOutboundTag = defaultRouteOutboundTag,
    rules = routeRules,
)

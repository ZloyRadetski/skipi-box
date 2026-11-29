// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.ProjectInfo
import app.skipi.app.config.TrafficConfigDocumentImportResult
import app.skipi.app.config.TrafficConfigLibraryOperations
import app.skipi.app.config.importTrafficConfigDocument
import app.skipi.app.model.SubscriptionRecord
import app.skipi.app.proxy.ProxyServerRow as RefreshServerRecord
import app.skipi.app.subscription.ResolvedEmbeddedSubscriptionConfig
import app.skipi.app.subscription.SubscriptionRefreshSnapshot
import features.config.ConfigProfile
import features.config.TrafficConfigResourceSettings
import features.config.TrafficConfigState
import features.config.withSkipiSettingsReadFromRawConfig
import features.proxy.server.model.encodePersistedProxyServer

// Mapping between Desktop's JSON libraries and the shared refresh models, used by both the single and the
// batch subscription commit adapters.

/**
 * The refresh view of the stored servers. Rows that no longer decode are not part of it; the IDs in
 * [retainedOpaqueServerIds] tell the shared reconciliation which of them stay stored.
 */
internal fun DesktopServerLibrary.toRefreshSnapshot(
    subscriptions: List<SubscriptionRecord>,
    latencyByServerId: Map<Int, DesktopServerLatencyResult>,
    retainedOpaqueServerIds: Set<Int>,
): SubscriptionRefreshSnapshot = SubscriptionRefreshSnapshot(
    subscriptions = subscriptions,
    servers = servers.mapNotNull { stored ->
        val server = stored.decode().getOrNull() ?: return@mapNotNull null
        RefreshServerRecord(
            id = stored.id,
            groupId = stored.subscriptionId ?: DesktopManualSubscriptionGroupId,
            server = server,
            latency = latencyByServerId[stored.id].toRefreshLatency(),
        )
    },
    nextServerId = effectiveNextServerId,
    selectedServerId = selectedServerId ?: DesktopNoSelectedServerId,
    retainedServerIds = retainedOpaqueServerIds,
)

/**
 * Writes a reconciled snapshot back over [currentLibrary]. Rows that do not decode keep their place unless
 * they belong to one of [appliedSubscriptionIds]; unchanged servers keep their stored text.
 */
internal fun SubscriptionRefreshSnapshot.toDesktopServerLibrary(
    currentLibrary: DesktopServerLibrary,
    appliedSubscriptionIds: Set<Int>,
): DesktopServerLibrary {
    val oldVisibleById = currentLibrary.servers.mapNotNull { stored ->
        val server = stored.decode().getOrNull() ?: return@mapNotNull null
        stored.id to (stored to server)
    }.toMap()
    val encodedVisible = servers.map { record ->
        val rawSubscriptionId = record.groupId.takeUnless { groupId -> groupId == DesktopManualSubscriptionGroupId }
        oldVisibleById[record.id]
            ?.takeIf { (oldRaw, oldServer) ->
                oldRaw.subscriptionId == rawSubscriptionId && oldServer == record.server
            }
            ?.first
            ?: DesktopStoredProxyServer(
                id = record.id,
                serverJson = record.server.encodePersistedProxyServer(),
                subscriptionId = rawSubscriptionId,
            )
    }

    var visibleIndex = 0
    val mergedServers = buildList {
        currentLibrary.servers.forEach { stored ->
            if (stored.decode().isFailure) {
                if (stored.subscriptionId !in appliedSubscriptionIds) add(stored)
            } else if (visibleIndex < encodedVisible.size) {
                add(encodedVisible[visibleIndex++])
            }
        }
        while (visibleIndex < encodedVisible.size) add(encodedVisible[visibleIndex++])
    }
    val resultingIds = mergedServers.mapTo(hashSetOf(), DesktopStoredProxyServer::id)
    val selectedId = selectedServerId
        .takeIf { it in resultingIds }
        ?: currentLibrary.selectedServerId?.takeIf { it in resultingIds }
        ?: mergedServers.firstOrNull()?.id
    val nextIdAfterRows = mergedServers.maxOfOrNull(DesktopStoredProxyServer::id)
        ?.let { id -> if (id >= Int.MAX_VALUE) Int.MAX_VALUE else id + 1 }
        ?: 1

    return currentLibrary.copy(
        selectedServerId = selectedId,
        servers = mergedServers,
        nextServerId = maxOf(currentLibrary.effectiveNextServerId, nextServerId, nextIdAfterRows),
    )
}

/**
 * Imports the profile a subscription carries into this library. Routing JSON is converted by the shared
 * import. Throws when the document is not a usable profile.
 */
internal fun DesktopConfigLibrary.importEmbeddedSubscriptionConfig(
    config: ResolvedEmbeddedSubscriptionConfig,
): TrafficConfigDocumentImportResult = importTrafficConfigDocument(
    trafficConfigs = configs.map { profile -> profile.toRefreshTrafficConfigState() },
    nextTrafficConfigId = TrafficConfigLibraryOperations.normalize(this).nextConfigId,
    activeTrafficConfigId = selectedConfigId ?: DesktopNoSelectedConfigId,
    content = config.content,
    activate = config.activate,
    fallbackName = config.fallbackName,
    sourceUrl = config.sourceUrl,
    newProfileResourceSettings = TrafficConfigResourceSettings(
        userAgent = versionedDesktopProfileResourceUserAgent(ProjectInfo.VERSION_NAME),
    ),
)

internal fun TrafficConfigDocumentImportResult.toDesktopConfigLibrary(): DesktopConfigLibrary =
    DesktopConfigLibrary(
        selectedConfigId = activeTrafficConfigId.takeIf { activeId ->
            trafficConfigs.any { trafficConfig -> trafficConfig.id == activeId }
        },
        configs = trafficConfigs.map { profile -> profile.toDesktopConfigProfile() },
        nextConfigId = nextTrafficConfigId,
    )

private fun ConfigProfile.toRefreshTrafficConfigState(): TrafficConfigState =
    TrafficConfigState(
        id = id,
        name = name,
        rawConfig = content,
        sourceUrl = sourceUrl,
        updateLocked = updateLocked,
        lastUpdatedAtMillis = lastUpdatedAtMillis,
    ).withSkipiSettingsReadFromRawConfig().copy(
        id = id,
        name = name,
        sourceUrl = sourceUrl,
        updateLocked = updateLocked,
        lastUpdatedAtMillis = lastUpdatedAtMillis,
    )

private fun TrafficConfigState.toDesktopConfigProfile() = ConfigProfile(
    id = id,
    name = name,
    content = rawConfig,
    sourceUrl = sourceUrl,
    updateLocked = updateLocked,
    lastUpdatedAtMillis = lastUpdatedAtMillis,
)

private fun DesktopServerLatencyResult?.toRefreshLatency(): String = when (this) {
    is DesktopServerLatencyResult.Success -> "$milliseconds ms"
    DesktopServerLatencyResult.Timeout -> "timeout"
    is DesktopServerLatencyResult.Error -> message
    null -> ""
}

private const val DesktopManualSubscriptionGroupId = Int.MIN_VALUE
private const val DesktopNoSelectedServerId = 0
private const val DesktopNoSelectedConfigId = 0

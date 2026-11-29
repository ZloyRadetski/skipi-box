// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.model.SubscriptionRecord
import app.skipi.app.subscription.ResolvedEmbeddedSubscriptionConfig
import app.skipi.app.subscription.SubscriptionRefreshCommitPort
import app.skipi.app.subscription.SubscriptionRefreshReconciliationResult
import app.skipi.app.subscription.SubscriptionRefreshSnapshot
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException

/**
 * Maps the shared single-refresh commit contract onto Desktop's current JSON libraries.
 *
 * The subscription ID scopes opaque target rows that are not representable by the shared
 * server records. All store reads happen at the commit boundary; network loading is owned by
 * the shared refresh operation and the Desktop transport callback.
 */
internal class DesktopSubscriptionRefreshCommitAdapter(
    private val subscriptionId: Int,
    private val subscriptionRepository: DesktopSubscriptionRepository,
    private val proxyServerRepository: DesktopProxyServerRepository,
    private val readConfigs: () -> DesktopConfigLibrary,
    private val saveConfigs: (DesktopConfigLibrary) -> Result<Unit>,
    private val publishConfigs: (DesktopConfigLibrary) -> Unit,
    private val readLatencyByServerId: () -> Map<Int, DesktopServerLatencyResult>,
    private val publishLatencyByServerId: (Map<Int, DesktopServerLatencyResult>) -> Unit,
) : SubscriptionRefreshCommitPort {
    var serverLibraryChanged: Boolean = false
        private set

    var profileLibraryChanged: Boolean = false
        private set

    var previousSelectedServerId: Int? = null
        private set

    var currentSelectedServerId: Int? = null
        private set

    override suspend fun updateServers(
        reconcileLatest: (SubscriptionRefreshSnapshot) -> SubscriptionRefreshReconciliationResult,
    ): SubscriptionRefreshReconciliationResult {
        currentCoroutineContext().ensureActive()
        serverLibraryChanged = false
        profileLibraryChanged = false
        previousSelectedServerId = null
        currentSelectedServerId = null

        var reconciliation: SubscriptionRefreshReconciliationResult? = null
        var previousServerLibrary: DesktopServerLibrary? = null
        var updatedLatencyByServerId: Map<Int, DesktopServerLatencyResult>? = null
        val updatedServerLibrary = proxyServerRepository.updateLibrary { latestLibrary ->
            previousServerLibrary = latestLibrary
            val latencyByServerId = readLatencyByServerId()
            val result = reconcileLatest(
                latestLibrary.toRefreshSnapshot(
                    subscriptions = subscriptionRepository.catalog.value.subscriptions,
                    latencyByServerId = latencyByServerId,
                    retainedOpaqueServerIds = latestLibrary.servers.asSequence()
                        .filter { stored -> stored.subscriptionId != subscriptionId && stored.decode().isFailure }
                        .map(DesktopStoredProxyServer::id)
                        .toSet(),
                ),
            )
            reconciliation = result
            if (!result.applicable) {
                latestLibrary
            } else {
                val updatedLibrary = result.snapshot.toDesktopServerLibrary(
                    currentLibrary = latestLibrary,
                    appliedSubscriptionIds = setOf(subscriptionId),
                )
                val visibleIds = updatedLibrary.servers.mapTo(hashSetOf(), DesktopStoredProxyServer::id)
                updatedLatencyByServerId = latencyByServerId.filterKeys { serverId -> serverId in visibleIds }
                updatedLibrary
            }
        }

        val result = checkNotNull(reconciliation) { "Subscription server reconciliation did not run" }
        if (result.applicable) {
            publishLatencyByServerId(checkNotNull(updatedLatencyByServerId))
            val previous = checkNotNull(previousServerLibrary)
            previousSelectedServerId = previous.selectedServerId
            currentSelectedServerId = updatedServerLibrary.selectedServerId
            serverLibraryChanged = previous.servers != updatedServerLibrary.servers ||
                previous.selectedServerId != updatedServerLibrary.selectedServerId
        }
        return result
    }

    override suspend fun updateSubscription(
        subscriptionId: Int,
        transform: (SubscriptionRecord?) -> SubscriptionRecord?,
    ): SubscriptionRecord? {
        currentCoroutineContext().ensureActive()
        var updatedSubscription: SubscriptionRecord? = null
        subscriptionRepository.updateCatalog { latestCatalog ->
            val current = latestCatalog.subscriptions.firstOrNull { it.id == subscriptionId }
            val updated = transform(current)
            updatedSubscription = updated
            if (updated == null) {
                latestCatalog
            } else {
                latestCatalog.copy(
                    subscriptions = latestCatalog.subscriptions.map { existing ->
                        if (existing.id == subscriptionId) updated else existing
                    },
                )
            }
        }
        return updatedSubscription
    }

    override suspend fun applyEmbeddedConfig(config: ResolvedEmbeddedSubscriptionConfig): Boolean {
        currentCoroutineContext().ensureActive()
        profileLibraryChanged = false
        val latestLibrary = readConfigs()
        val imported = try {
            latestLibrary.importEmbeddedSubscriptionConfig(config)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            // Android treats an invalid imported profile as best effort after subscription data
            // has been committed. Keep persistence outside this catch so save failures still
            // surface as PROFILE failures from the shared commit operation.
            return false
        }
        currentCoroutineContext().ensureActive()
        val updatedLibrary = imported.toDesktopConfigLibrary()
        commitRefreshedConfigLibrary(
            original = latestLibrary,
            updated = updatedLibrary,
            saveConfigs = saveConfigs,
            publishConfigs = publishConfigs,
            readConfigs = readConfigs,
            proxyServerRepository = proxyServerRepository,
            onActiveProfileChanged = { changed -> profileLibraryChanged = changed },
        )
        return true
    }
}

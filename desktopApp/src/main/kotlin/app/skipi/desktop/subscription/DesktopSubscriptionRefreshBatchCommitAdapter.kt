// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.subscription.LoadedSubscriptionRefresh
import app.skipi.app.subscription.ResolvedEmbeddedSubscriptionConfig
import app.skipi.app.subscription.SubscriptionRefreshBatchCommitPort
import app.skipi.app.subscription.SubscriptionRefreshBatchReconciliationResult
import app.skipi.app.subscription.SubscriptionRefreshSnapshot
import app.skipi.app.subscription.subscriptionRefreshRequestIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Persists one successful multi-subscription refresh through Desktop's current JSON libraries. */
internal class DesktopSubscriptionRefreshBatchCommitAdapter(
    private val loaded: List<LoadedSubscriptionRefresh>,
    private val subscriptionRepository: DesktopSubscriptionRepository,
    private val proxyServerRepository: DesktopProxyServerRepository,
    private val readConfigs: () -> DesktopConfigLibrary,
    private val saveConfigs: (DesktopConfigLibrary) -> Result<Unit>,
    private val publishConfigs: (DesktopConfigLibrary) -> Unit,
    private val readLatencyByServerId: () -> Map<Int, DesktopServerLatencyResult>,
    private val publishLatencyByServerId: (Map<Int, DesktopServerLatencyResult>) -> Unit,
) : SubscriptionRefreshBatchCommitPort {
    var serverLibraryChanged: Boolean = false
        private set

    var profileLibraryChanged: Boolean = false
        private set

    var previousSelectedServerId: Int? = null
        private set

    var currentSelectedServerId: Int? = null
        private set

    private var serverResult: SubscriptionRefreshBatchReconciliationResult? = null

    override suspend fun updateServers(
        reconcileLatest: (SubscriptionRefreshSnapshot) -> SubscriptionRefreshBatchReconciliationResult,
    ): SubscriptionRefreshBatchReconciliationResult {
        currentCoroutineContext().ensureActive()
        serverLibraryChanged = false
        profileLibraryChanged = false
        previousSelectedServerId = null
        currentSelectedServerId = null
        serverResult = null
        subscriptionRepository.refresh()

        var result: SubscriptionRefreshBatchReconciliationResult? = null
        var previousLibrary: DesktopServerLibrary? = null
        var updatedLatencyByServerId: Map<Int, DesktopServerLatencyResult>? = null
        val updatedLibrary = proxyServerRepository.updateLibrary { latestLibrary ->
            previousLibrary = latestLibrary
            val latencyByServerId = readLatencyByServerId()
            val latestSubscriptions = subscriptionRepository.catalog.value.subscriptions
            val refreshableSourceIds = loaded.asSequence()
                .map(LoadedSubscriptionRefresh::sourceIdentity)
                .filter { identity ->
                    latestSubscriptions.any { current -> subscriptionRefreshRequestIdentity(current) == identity }
                }
                .mapTo(mutableSetOf()) { identity -> identity.id }
            val current = latestLibrary.toRefreshSnapshot(
                subscriptions = latestSubscriptions,
                latencyByServerId = latencyByServerId,
                retainedOpaqueServerIds = latestLibrary.servers.asSequence()
                    .filter { stored ->
                        stored.decode().isFailure && stored.subscriptionId !in refreshableSourceIds
                    }
                    .map(DesktopStoredProxyServer::id)
                    .toSet(),
            )
            val reconciled = reconcileLatest(current)
            result = reconciled
            if (!reconciled.applicable) {
                latestLibrary
            } else {
                val keptIds = reconciled.snapshot.servers.mapTo(hashSetOf()) { server -> server.id }
                updatedLatencyByServerId = latencyByServerId.filterKeys { serverId -> serverId in keptIds }
                reconciled.snapshot.toDesktopServerLibrary(
                    currentLibrary = latestLibrary,
                    appliedSubscriptionIds = reconciled.appliedSubscriptionIds.toSet(),
                )
            }
        }

        val reconciled = checkNotNull(result) { "Desktop batch server reconciliation did not run" }
        serverResult = reconciled
        if (reconciled.applicable) {
            publishLatencyByServerId(checkNotNull(updatedLatencyByServerId))
            val previous = checkNotNull(previousLibrary)
            previousSelectedServerId = previous.selectedServerId
            currentSelectedServerId = updatedLibrary.selectedServerId
            serverLibraryChanged = previous.servers != updatedLibrary.servers ||
                previous.selectedServerId != updatedLibrary.selectedServerId
        }
        return reconciled
    }

    override suspend fun updateMetadataAndProfiles(
        applyLatest: (SubscriptionRefreshSnapshot) -> SubscriptionRefreshBatchReconciliationResult,
    ): SubscriptionRefreshBatchReconciliationResult {
        val serverSnapshot = checkNotNull(serverResult) {
            "Desktop batch metadata cannot be applied before its server catalog"
        }.snapshot

        var result: SubscriptionRefreshBatchReconciliationResult? = null
        subscriptionRepository.updateCatalog { latestCatalog ->
            val reconciled = applyLatest(
                serverSnapshot.copy(subscriptions = latestCatalog.subscriptions),
            )
            result = reconciled
            if (!reconciled.applicable) {
                latestCatalog
            } else {
                latestCatalog.copy(subscriptions = reconciled.snapshot.subscriptions)
            }
        }

        val reconciled = checkNotNull(result) { "Desktop batch metadata reconciliation did not run" }
        if (!reconciled.applicable) return reconciled
        importEmbeddedConfigs(reconciled.resolvedEmbeddedConfigs)
        return reconciled
    }

    private suspend fun importEmbeddedConfigs(configs: List<ResolvedEmbeddedSubscriptionConfig>) {
        if (configs.isEmpty()) return
        val original = readConfigs()
        var updated = original
        configs.forEach { config ->
            updated = try {
                updated.importEmbeddedSubscriptionConfig(config).toDesktopConfigLibrary()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Android keeps subscription refresh successful when an embedded profile is invalid.
                updated
            }
        }
        if (updated == original) return

        commitRefreshedConfigLibrary(
            original = original,
            updated = updated,
            saveConfigs = saveConfigs,
            publishConfigs = publishConfigs,
            readConfigs = readConfigs,
            proxyServerRepository = proxyServerRepository,
            onActiveProfileChanged = { changed -> profileLibraryChanged = changed },
        )
    }
}

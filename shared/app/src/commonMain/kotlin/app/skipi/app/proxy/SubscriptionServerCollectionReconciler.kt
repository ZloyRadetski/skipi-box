// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.proxy

import features.proxy.server.model.ChainProxy
import features.proxy.server.model.Custom
import features.proxy.server.model.ProvidedBalancer
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.displayRemarks
import features.proxy.server.model.isCompositeProxyServer
import features.proxy.server.model.providedBalancer
import features.subscription.SubscriptionServerCandidate
import features.subscription.reconcileSubscriptionServers

/** Portable input for reconciling one refreshed subscription group. */
data class SubscriptionServerCollectionUpdate(
    val groupId: Int,
    val servers: List<ProxyServer<*>>,
    val autoOverrideRules: Boolean?,
)

/**
 * Reconciles refreshed subscription rows and all references that can point to them.
 * Rows outside updated groups are retained, and composite models are always copied
 * before their references change so previously emitted state remains immutable.
 */
fun reconcileSubscriptionServerCollection(
    servers: List<ProxyServerRow>,
    updates: List<SubscriptionServerCollectionUpdate>,
    nextServerId: Int,
    selectedServerId: Int,
    retainedServerIds: Set<Int> = emptySet(),
): ProxyServerCollectionResult {
    if (updates.isEmpty()) {
        return ProxyServerCollectionResult(servers, nextServerId, selectedServerId)
    }

    val updatesByGroupId = updates.associateBy(SubscriptionServerCollectionUpdate::groupId)
    val updatedGroupIds = updatesByGroupId.keys
    fun ProxyServerRow.isDownloaded() = groupId in updatedGroupIds &&
        (!server.isCompositeProxyServer() || (server as? StrategyGroup)?.sourceBalancerTag != null)
    val existingDownloadedServersByGroup = servers
        .filter { row -> row.isDownloaded() }
        .groupBy(ProxyServerRow::groupId)
    val oldIdToNewId = mutableMapOf<Int, Int>()
    // A chain keeps the id of a hop that is gone, so no id a chain points at may be handed out again.
    var nextId = maxOf(
        nextServerId,
        servers.flatMap { row -> row.server.chainMemberIdsToReserve() }.maxOrNull()?.plus(1) ?: nextServerId,
    )

    val takenIds = (retainedServerIds + servers.map(ProxyServerRow::id)).toMutableSet()
    val importedServers = updates.flatMap { update ->
        val downloaded = existingDownloadedServersByGroup[update.groupId].orEmpty()
        val balancers = update.groupsOfBalancers()
        val previousBalancers = downloaded.matchedTo(balancers.values)
        val candidates = downloaded.filter { row -> row.server !is StrategyGroup && row !in previousBalancers.values }
        val candidatesById = candidates.associateBy(ProxyServerRow::id)
        val reconciliation = reconcileSubscriptionServers(
            previous = candidates.map { candidate ->
                SubscriptionServerCandidate(id = candidate.id, server = candidate.server)
            },
            incoming = update.servers.filterNot { server -> server in balancers },
            firstNewServerId = nextId,
            occupiedIds = takenIds,
        )
        nextId = reconciliation.nextServerId
        oldIdToNewId.putAll(reconciliation.oldIdToNewId)

        val plainServers = reconciliation.servers.map { reconciled ->
            val preserved = reconciled.matchedPreviousId?.let(candidatesById::get)
            val imported = reconciled.server
            val server = if (imported is Custom && update.autoOverrideRules != null) {
                imported.copy(overrideInboundAndDns = update.autoOverrideRules)
            } else {
                imported
            }
            ProxyServerRow(
                id = reconciled.id,
                groupId = update.groupId,
                server = server,
                latency = preserved?.latency.orEmpty(),
            )
        }
        takenIds += plainServers.map(ProxyServerRow::id)

        // The groups go where their balancers stood among the servers.
        val idsByName = plainServers.asReversed().associate { row -> row.server.displayRemarks().trim() to row.id }
        val remainingPlain = plainServers.iterator()
        val remainingBalancers = previousBalancers.toMutableMap()
        update.servers.map { incoming ->
            val balancer = balancers[incoming] ?: return@map remainingPlain.next()
            val previous = remainingBalancers.remove(balancer)
            val id = previous?.id ?: generateSequence(nextId) { it + 1 }.first { it !in takenIds }.also { nextId = it + 1 }
            takenIds += id
            ProxyServerRow(
                id = id,
                groupId = update.groupId,
                server = balancer.group.copy(proxyServerIds = balancer.memberNames.map(idsByName::getValue).distinct()),
                latency = previous?.latency.orEmpty(),
            )
        }
    }

    val existingCompositeServers = servers.filter { row -> row.server.isCompositeProxyServer() && !row.isDownloaded() }
    val otherServers = servers.filterNot { row ->
        row.groupId in updatedGroupIds || row.server.isCompositeProxyServer()
    }
    val validServerIds = (importedServers + otherServers + existingCompositeServers)
        .mapTo(mutableSetOf(), ProxyServerRow::id)
        .apply { addAll(retainedServerIds) }

    val updatedCompositeServers = existingCompositeServers.map { row ->
        val updatedServer = when (val composite = row.server) {
            is StrategyGroup -> {
                val currentIds = composite.proxyServerIds
                val remappedIds = currentIds.map { id -> oldIdToNewId[id] ?: id }
                val filteredIds = remappedIds.filter { id -> id in validServerIds }
                val finalIds = when {
                    filteredIds.isNotEmpty() -> filteredIds
                    importedServers.isNotEmpty() -> importedServers.take(currentIds.size).map(ProxyServerRow::id)
                    else -> currentIds
                }
                val selectedId = composite.selectedMemberId
                val remappedSelectedId = selectedId?.let { id -> oldIdToNewId[id] ?: id }
                val finalSelectedId = when {
                    remappedSelectedId == null -> null
                    remappedSelectedId in validServerIds -> remappedSelectedId
                    finalIds.isNotEmpty() -> finalIds.first()
                    else -> remappedSelectedId
                }
                if (finalIds == currentIds && finalSelectedId == selectedId) composite
                else composite.copy(proxyServerIds = finalIds, selectedMemberId = finalSelectedId)
            }
            is ChainProxy -> {
                val currentIds = composite.proxyServerIds
                // A missing hop stays listed: dropping it would silently connect through a shorter chain,
                // while the outbound planner refuses a chain with a member it cannot find.
                val remappedIds = currentIds.map { id -> oldIdToNewId[id] ?: id }
                if (remappedIds == currentIds) composite else composite.copy(proxyServerIds = remappedIds)
            }
            else -> composite
        }
        if (updatedServer === row.server) row else row.copy(server = updatedServer)
    }

    val nextServers = importedServers + otherServers + updatedCompositeServers
    val selectedId = when {
        nextServers.any { row -> row.id == selectedServerId } -> selectedServerId
        selectedServerId in retainedServerIds -> selectedServerId
        else -> servers.firstOrNull { row -> row.groupId !in updatedGroupIds }?.id
            ?: nextServers.firstOrNull()?.id
            ?: selectedServerId
    }
    return ProxyServerCollectionResult(
        servers = nextServers,
        nextServerId = maxOf(nextServerId, nextId),
        selectedServerId = selectedId,
    )
}

/**
 * The balancers among the incoming servers that become proxy groups: those whose members are all listed in the same
 * subscription. Any other one stays a raw server, which balances by itself. So do all of them when the user keeps the
 * rules written in the JSON, because a group has none of its own.
 */
private fun SubscriptionServerCollectionUpdate.groupsOfBalancers(): Map<ProxyServer<*>, ProvidedBalancer> {
    if (autoOverrideRules == false) return emptyMap()
    val balancers = servers.mapNotNull { server -> (server as? Custom)?.providedBalancer()?.let { server to it } }.toMap()
    val listed = servers.filterNot { server -> server in balancers }.mapTo(hashSetOf()) { it.displayRemarks().trim() }
    return balancers.filterValues { balancer -> listed.containsAll(balancer.memberNames) }
}

/** The stored row of each balancer: its group, or the raw server an older version of SKIPI kept under the same name. */
private fun List<ProxyServerRow>.matchedTo(balancers: Collection<ProvidedBalancer>): Map<ProvidedBalancer, ProxyServerRow> {
    val free = toMutableList()
    return balancers.mapNotNull { balancer ->
        val tag = balancer.group.sourceBalancerTag
        val row = free.firstOrNull { (it.server as? StrategyGroup)?.sourceBalancerTag == tag }
            ?: free.firstOrNull { it.server is Custom && it.server.displayRemarks().trim() == balancer.group.remarks.trim() }
        row?.let { free -= it; balancer to it }
    }.toMap()
}

/**
 * Ids a chain points at, present or not, so allocators can stay above them. Ids too large to have been
 * allocated here (a crafted import) are ignored, or they would exhaust the counter.
 */
internal fun ProxyServer<*>.chainMemberIdsToReserve(): List<Int> =
    (this as? ChainProxy)?.proxyServerIds?.filter { id -> id < MaxAllocatedServerId }.orEmpty()

private const val MaxAllocatedServerId = 1_000_000_000

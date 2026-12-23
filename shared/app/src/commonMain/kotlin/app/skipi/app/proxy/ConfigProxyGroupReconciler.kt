// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.proxy

import app.skipi.app.model.ProxyServerCatalog
import app.skipi.app.model.ProxyServerRecord
import features.proxy.server.model.displayRemarks
import features.config.TrafficConfigState
import features.config.analyzeShadowrocketConfig
import features.proxy.server.model.Custom
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.StrategyGroupConstants
import features.proxy.server.model.StrategyGroupDisplayMode
import features.proxy.server.model.canBeUsedInGeneratedProxyPlan
import features.proxy.server.model.isCompositeProxyServer
import features.proxy.server.model.toStrategyGroupTypeFromShadowrocketPolicy

/** The portable result of materializing profile-owned proxy groups. */
data class ConfigProxyGroupReconciliation(
    val servers: List<ProxyServerRow>,
    val nextServerId: Int,
    val selectedServerId: Int,
)

/**
 * [reconcileConfigProxyGroups] over the store's server catalogue. A server without a subscription is in
 * [manualGroupId]; a server keeps whether it is enabled.
 */
fun ProxyServerCatalog.withReconciledConfigProxyGroups(
    trafficConfigs: List<TrafficConfigState>,
    manualGroupId: Int,
    autoBalancerGroupId: Int,
    stripLeadingCountryFlag: (String) -> String,
): ProxyServerCatalog {
    val existingById = servers.associateBy(ProxyServerRecord::id)
    val result = reconcileConfigProxyGroups(
        trafficConfigs = trafficConfigs,
        servers = servers.map { server ->
            ProxyServerRow(
                id = server.id,
                groupId = server.sourceSubscriptionId ?: manualGroupId,
                server = server.server,
            )
        },
        nextServerId = nextServerId,
        selectedServerId = selectedServerId,
        autoBalancerGroupId = autoBalancerGroupId,
        stripLeadingCountryFlag = stripLeadingCountryFlag,
        retainedServerIds = retainedServerIds,
    )
    return copy(
        servers = result.servers.map { row ->
            ProxyServerRecord(
                id = row.id,
                server = row.server,
                sourceSubscriptionId = row.groupId.takeIf { it != manualGroupId },
                enabled = existingById[row.id]?.enabled ?: true,
            )
        },
        nextServerId = result.nextServerId,
        selectedServerId = result.selectedServerId,
    )
}

/**
 * Reconciles visible `[Proxy Group]` entries into proxy records while keeping
 * profile content authoritative and preserving stable IDs and user selection.
 *
 * [stripLeadingCountryFlag] is supplied by the host so this layer has no
 * dependency on app display utilities.
 */
fun reconcileConfigProxyGroups(
    trafficConfigs: List<TrafficConfigState>,
    servers: List<ProxyServerRow>,
    nextServerId: Int,
    selectedServerId: Int,
    autoBalancerGroupId: Int,
    stripLeadingCountryFlag: (String) -> String,
    retainedServerIds: Set<Int> = emptySet(),
): ConfigProxyGroupReconciliation {
    // A group shown "only if the config is active" keeps its record while another config is active: the mode
    // only decides where the group is listed (see isProxyServerGroupEntryVisible). Dropping it would give it a
    // new id on return, and a rule (On Demand, routing) that points at it would lose its target.
    val desired = trafficConfigs.flatMap { config ->
        config.rawConfig.analyzeShadowrocketConfig().proxyGroups
            .filter { group -> group.displayMode != StrategyGroupDisplayMode.NEVER }
            .map { ConfigAutoBalancerSource(config.id, it) }
    }
    val (existingGenerated, regularServers) = servers.partition { record ->
        (record.server as? StrategyGroup)?.sourceTrafficConfigId != null
    }

    val serverIdsByRemark = HashMap<String, MutableList<Int>>(regularServers.size * 2)
    regularServers.forEach { candidate ->
        val remarks = candidate.server.displayRemarks().trim().lowercase()
        val cleanRemarks = stripLeadingCountryFlag(remarks).trim().lowercase()
        serverIdsByRemark.getOrPut(remarks) { mutableListOf() }.add(candidate.id)
        if (cleanRemarks != remarks) {
            serverIdsByRemark.getOrPut(cleanRemarks) { mutableListOf() }.add(candidate.id)
        }
    }

    var nextId = nextServerId
    val generatedServers = desired.map { source ->
        val existing = existingGenerated.firstOrNull { record ->
            val strategy = record.server as StrategyGroup
            strategy.sourceTrafficConfigId == source.configId &&
                strategy.sourcePolicyGroupName.equals(source.group.name, ignoreCase = true)
        }
        val id = existing?.id ?: nextId++
        val existingStrategy = existing?.server as? StrategyGroup
        val resolvedMemberIds = source.group.members.flatMap { rawMember ->
            val cleanMember = rawMember.trim().removeSurrounding("\"").removeSurrounding("'").trim().lowercase()
            val cleanWithoutFlag = stripLeadingCountryFlag(cleanMember).trim().lowercase()
            when {
                cleanMember == ".*" -> regularServers.filter { record ->
                    !record.server.isCompositeProxyServer() &&
                        (record.server !is Custom || record.server.canBeUsedInGeneratedProxyPlan())
                }.map { it.id }
                else -> serverIdsByRemark[cleanMember] ?: serverIdsByRemark[cleanWithoutFlag].orEmpty()
            }
        }.distinct()
        val effectiveMemberIds = resolvedMemberIds.ifEmpty {
            existingStrategy?.proxyServerIds.orEmpty()
        }
        val effectiveSelectedMemberId = existingStrategy?.selectedMemberId
            ?.takeIf { memberId -> memberId in effectiveMemberIds || effectiveMemberIds.isEmpty() }
            ?: effectiveMemberIds.firstOrNull()

        ProxyServerRow(
            id = id,
            groupId = autoBalancerGroupId,
            latency = existing?.latency.orEmpty(),
            server = StrategyGroup(
                remarks = source.group.name,
                strategy = source.group.type.toStrategyGroupTypeFromShadowrocketPolicy(),
                proxyServerIds = effectiveMemberIds,
                selectedMemberId = effectiveSelectedMemberId,
                displayMode = source.group.displayMode,
                showInAutoBalancerList = source.group.displayMode != StrategyGroupDisplayMode.NEVER,
                sourceTrafficConfigId = source.configId,
                sourcePolicyGroupName = source.group.name,
                probeInterval = source.group.intervalSeconds?.let { "${it}s" } ?: StrategyGroupConstants.DEFAULT_PROBE_INTERVAL,
                probeTimeout = source.group.timeoutSeconds?.let { "${it}s" } ?: existingStrategy?.probeTimeout ?: "5s",
                probeUrl = source.group.url,
                enableBurstProbe = source.group.enableBurstProbe,
            ),
        )
    }
    val resolvedServers = regularServers + generatedServers
    val resolvedSelectedId = selectedServerId.takeIf { selectedId ->
        resolvedServers.any { record -> record.id == selectedId } || selectedId in retainedServerIds
    } ?: resolvedServers.firstOrNull()?.id ?: selectedServerId

    return ConfigProxyGroupReconciliation(
        servers = resolvedServers,
        nextServerId = maxOf(nextServerId, nextId),
        selectedServerId = resolvedSelectedId,
    )
}

private data class ConfigAutoBalancerSource(
    val configId: Int,
    val group: features.config.ShadowrocketPolicyGroup,
)

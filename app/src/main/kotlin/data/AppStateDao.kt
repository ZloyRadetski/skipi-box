// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.AppState
import app.ProxyServerState

@Dao
internal abstract class AppStateDao {
    private companion object {
        /** SQLite before 3.32 takes at most 999 parameters in one statement. */
        const val MaxQueryIds = 900
    }

    @Transaction
    open suspend fun loadState(): PersistedAppState {
        return PersistedAppState(
            subscriptionGroups = findSubscriptionGroups(),
            proxyServers = findProxyServerList(),
            routingRules = findRoutingRules(),
            proxyAppListSelectedApps = findProxyAppListSelectedApps(),
        )
    }

    @Transaction
    open suspend fun saveState(previousState: AppState, nextState: AppState, replaceAll: Boolean) {
        saveLists(previousState, nextState, replaceAll)
    }

    private suspend fun saveLists(previousState: AppState, nextState: AppState, replaceAll: Boolean) {
        if (replaceAll || previousState.subscriptionGroups != nextState.subscriptionGroups) {
            replaceSubscriptionGroups(nextState.subscriptionGroups.mapIndexed { index, group ->
                SubscriptionGroupEntity.from(index, group)
            })
        }

        if (replaceAll) {
            replaceProxyServerList(nextState.proxyServers)
        } else {
            updateProxyServerList(previousState, nextState)
        }

        if (replaceAll || previousState.routeRules != nextState.routeRules) {
            replaceRoutingRules(nextState.routeRules.mapIndexed { index, rule ->
                RouteRuleEntity.from(index, rule)
            })
        }

        if (replaceAll || previousState.proxyAppListSelectedApps != nextState.proxyAppListSelectedApps) {
            replaceProxyAppListSelectedApps(nextState.proxyAppListSelectedApps.mapIndexed { index, packageKey ->
                ProxyAppListSelectedAppEntity(position = index, packageKey = packageKey)
            })
        }
    }

    @Query("SELECT * FROM subscription_groups ORDER BY position ASC")
    protected abstract suspend fun findSubscriptionGroups(): List<SubscriptionGroupEntity>

    @Query("SELECT * FROM proxy_servers ORDER BY position ASC")
    protected abstract suspend fun findProxyServerList(): List<ProxyServerEntity>

    @Query("SELECT id, position, groupId FROM proxy_servers")
    protected abstract suspend fun findProxyServerPlacements(): List<ProxyServerPlacement>

    @Query("SELECT * FROM proxy_servers WHERE id IN (:ids)")
    protected abstract suspend fun findProxyServers(ids: List<Int>): List<ProxyServerEntity>

    @Query("UPDATE proxy_servers SET position = :position, groupId = :groupId WHERE id = :id")
    protected abstract suspend fun moveProxyServer(id: Int, position: Int, groupId: Int)

    @Query("DELETE FROM proxy_servers WHERE id IN (:ids)")
    protected abstract suspend fun deleteProxyServers(ids: List<Int>)

    @Query("SELECT * FROM routing_rules ORDER BY position ASC")
    protected abstract suspend fun findRoutingRules(): List<RouteRuleEntity>

    @Query("SELECT * FROM proxy_app_list_selected_apps ORDER BY position ASC")
    protected abstract suspend fun findProxyAppListSelectedApps(): List<ProxyAppListSelectedAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertSubscriptionGroups(entities: List<SubscriptionGroupEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertProxyServerList(entities: List<ProxyServerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertRoutingRules(entities: List<RouteRuleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insertProxyAppListSelectedApps(entities: List<ProxyAppListSelectedAppEntity>)

    @Query("DELETE FROM subscription_groups")
    protected abstract suspend fun deleteSubscriptionGroups()

    @Query("DELETE FROM proxy_servers")
    protected abstract suspend fun deleteProxyServerList()

    @Query("DELETE FROM routing_rules")
    protected abstract suspend fun deleteRoutingRules()

    @Query("DELETE FROM proxy_app_list_selected_apps")
    protected abstract suspend fun deleteProxyAppListSelectedApps()

    private suspend fun replaceSubscriptionGroups(entities: List<SubscriptionGroupEntity>) {
        deleteSubscriptionGroups()
        insertSubscriptionGroups(entities)
    }

    /** Writes the whole list; rows this version cannot read are carried over. */
    private suspend fun replaceProxyServerList(servers: List<ProxyServerState>) {
        val kept = findProxyServerList().filter { it.isUndecodable() }
        deleteProxyServerList()
        insertProxyServerList(
            servers.mapIndexed { index, server -> ProxyServerEntity.from(index, server) } +
                kept.movedOffIds(servers),
        )
    }

    /**
     * Writes only the servers that were added, changed, moved or removed, ending with the table a full
     * replacement would give. [previousState] tells which stored servers are unchanged, so they are not
     * encoded again; positions are compared with the stored ones, which may have gaps.
     */
    private suspend fun updateProxyServerList(previousState: AppState, nextState: AppState) {
        val contentChanged = !previousState.proxyServers.hasSamePersistedContent(nextState.proxyServers)
        val removedGroups = previousState.subscriptionGroups.mapTo(HashSet()) { it.id } -
            nextState.subscriptionGroups.mapTo(HashSet()) { it.id }
        if (!contentChanged && removedGroups.isEmpty()) return

        val stored = findProxyServerPlacements().associateBy { it.id }
        val previous = previousState.proxyServers.associateBy { it.id }
        // Stored rows that never were in the list: unreadable ones, or those of a removed protocol.
        val unlisted = stored.keys.filterNot(previous::containsKey)
            .chunked(MaxQueryIds)
            .flatMap { findProxyServers(it) }
        val (kept, dropped) = unlisted.partition { it.isUndecodable() }
        val (orphaned, surviving) = kept.partition { it.groupId in removedGroups }
        val next = nextState.proxyServers.withIndex().associateBy { it.value.id }

        val deleted = orphaned.map { it.id } +
            if (contentChanged) {
                dropped.map { it.id } + stored.keys.filter { it in previous && it !in next }
            } else {
                emptyList()
            }
        deleted.chunked(MaxQueryIds).forEach { deleteProxyServers(it) }
        if (!contentChanged) return

        // A kept row whose id a listed server now uses gets another one before that server is written.
        val reassigned = surviving.filter { it.id in next }
        if (reassigned.isNotEmpty()) {
            val moved = surviving.movedOffIds(nextState.proxyServers)
                .filterIndexed { index, row -> row.id != surviving[index].id }
            reassigned.map { it.id }.chunked(MaxQueryIds).forEach { deleteProxyServers(it) }
            insertProxyServerList(moved)
        }

        val written = mutableListOf<ProxyServerEntity>()
        next.values.forEach { (index, server) ->
            val placement = stored[server.id]
            if (placement == null || previous[server.id]?.server != server.server) {
                written += ProxyServerEntity.from(index, server)
            } else if (placement.position != index || placement.groupId != server.groupId) {
                moveProxyServer(server.id, index, server.groupId)
            }
        }
        insertProxyServerList(written)
    }

    /** The same rows, with a new id for each whose id one of [servers] uses. */
    private fun List<ProxyServerEntity>.movedOffIds(servers: List<ProxyServerState>): List<ProxyServerEntity> {
        val used = servers.mapTo(HashSet()) { it.id }
        var highest = maxOf(used.maxOrNull() ?: 0, maxOfOrNull { it.id } ?: 0)
        return map { row -> if (row.id in used) row.copy(id = ++highest) else row }
    }

    private suspend fun replaceRoutingRules(entities: List<RouteRuleEntity>) {
        deleteRoutingRules()
        insertRoutingRules(entities)
    }

    private suspend fun replaceProxyAppListSelectedApps(entities: List<ProxyAppListSelectedAppEntity>) {
        deleteProxyAppListSelectedApps()
        insertProxyAppListSelectedApps(entities)
    }
}

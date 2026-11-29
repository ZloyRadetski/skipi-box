// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import app.ProxyServerState
import app.skipi.app.home.moveProxyHomeItem
import features.proxy.server.model.VLESS
import features.subscription.DefaultSubscriptionGroupId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ProxyServerReorderTest {

    private fun createServer(id: Int, remarks: String, groupId: Int = AutoBalancerGroupId): ProxyServerState {
        return ProxyServerState(
            id = id,
            groupId = groupId,
            server = VLESS(
                remarks = remarks,
                id = "4219d973-8792-462f-8747-df766f70f137",
                server = "example.com",
                port = "443",
            ),
        )
    }

    @Test
    fun testReorderVisibleServerByIdMovesForward() {
        val server1 = createServer(101, "Balancer 1")
        val server2 = createServer(102, "Balancer 2")
        val server3 = createServer(103, "Balancer 3")
        val list = listOf(server1, server2, server3)

        val reordered = moveProxyHomeItem(items = list, fromId = 101, toId = 103, idOf = ProxyServerState::id)
        assertEquals(listOf(102, 103, 101), reordered.map { it.id })
    }

    @Test
    fun testReorderVisibleServerByIdMovesBackward() {
        val server1 = createServer(101, "Balancer 1")
        val server2 = createServer(102, "Balancer 2")
        val server3 = createServer(103, "Balancer 3")
        val list = listOf(server1, server2, server3)

        val reordered = moveProxyHomeItem(items = list, fromId = 103, toId = 101, idOf = ProxyServerState::id)
        assertEquals(listOf(103, 101, 102), reordered.map { it.id })
    }

    @Test
    fun testReorderVisibleServerByIdWithUnknownOrSameIdReturnsSameList() {
        val server1 = createServer(101, "Balancer 1")
        val server2 = createServer(102, "Balancer 2")
        val list = listOf(server1, server2)

        assertSame(list, moveProxyHomeItem(items = list, fromId = 101, toId = 101, idOf = ProxyServerState::id))
        assertSame(list, moveProxyHomeItem(items = list, fromId = 999, toId = 101, idOf = ProxyServerState::id))
        assertSame(list, moveProxyHomeItem(items = list, fromId = 101, toId = 999, idOf = ProxyServerState::id))
    }

    @Test
    fun testReorderVisibleServerByIdInMixedGroupList() {
        val regular1 = createServer(1, "Server 1", groupId = 0)
        val balancer1 = createServer(10, "AutoBalancer 1", groupId = AutoBalancerGroupId)
        val balancer2 = createServer(20, "AutoBalancer 2", groupId = AutoBalancerGroupId)
        val balancer3 = createServer(30, "AutoBalancer 3", groupId = AutoBalancerGroupId)
        val regular2 = createServer(2, "Server 2", groupId = 0)
        val list = listOf(regular1, balancer1, balancer2, balancer3, regular2)

        val reordered = moveProxyHomeItem(items = list, fromId = 10, toId = 30, idOf = ProxyServerState::id)
        assertEquals(listOf(1, 20, 30, 10, 2), reordered.map { it.id })
    }

    @Test
    fun reorderUsesNeighborsRemainingAfterAndroidRemarksSearch() {
        val sourceOrder = listOf(
            createServer(1, "Search match first", groupId = DefaultSubscriptionGroupId),
            createServer(2, "Hidden by search", groupId = DefaultSubscriptionGroupId),
            createServer(3, "Search match second", groupId = DefaultSubscriptionGroupId),
        )
        val visiblePageOrder = sourceOrder.filter { server ->
            server.server.getInfo().remarks.contains("search match", ignoreCase = true)
        }

        assertEquals(listOf(1, 3), visiblePageOrder.map { it.id })
        val reordered = moveProxyHomeItem(
            items = sourceOrder,
            fromId = visiblePageOrder.first().id,
            toId = visiblePageOrder.last().id,
            idOf = ProxyServerState::id,
        )
        assertEquals(listOf(2, 3, 1), reordered.map { it.id })
    }
}

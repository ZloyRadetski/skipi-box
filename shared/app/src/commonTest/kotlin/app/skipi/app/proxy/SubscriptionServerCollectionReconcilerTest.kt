// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.proxy

import features.proxy.server.model.ChainProxy
import features.proxy.server.model.VLESS
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SubscriptionServerCollectionReconcilerTest {
    @Test
    fun refreshKeepsAChainHopThatLeftTheSubscription() {
        val result = reconcileSubscriptionServerCollection(
            servers = listOf(row(1, "one"), row(2, "two"), row(3, "three"), chain(99, listOf(1, 2, 3))),
            updates = listOf(update(node("one"), node("three"))),
            nextServerId = 100,
            selectedServerId = 99,
        )

        assertEquals(listOf(1, 2, 3), result.chainIds(99))
    }

    @Test
    fun refreshNeverHandsOutAnIdAChainStillPointsAt() {
        // The counter is behind the chain, as after a restore or an imported chain.
        val result = reconcileSubscriptionServerCollection(
            servers = listOf(row(1, "one"), chain(2, listOf(1, 7))),
            updates = listOf(update(node("one"), node("new"))),
            nextServerId = 7,
            selectedServerId = 1,
        )

        assertEquals(listOf(1, 7), result.chainIds(2))
        assertTrue(result.servers.none { it.id == 7 })
        assertTrue(result.nextServerId > 7)
    }

    private fun ProxyServerCollectionResult.chainIds(id: Int) =
        (servers.single { it.id == id }.server as ChainProxy).proxyServerIds

    private fun update(vararg servers: VLESS) =
        SubscriptionServerCollectionUpdate(groupId = 1, servers = servers.toList(), autoOverrideRules = null)

    private fun node(name: String) =
        VLESS(remarks = name, id = "00000000-0000-0000-0000-000000000000", server = "$name.example", port = "443")

    private fun row(id: Int, name: String) = ProxyServerRow(id = id, groupId = 1, server = node(name))

    private fun chain(id: Int, members: List<Int>) =
        ProxyServerRow(id = id, groupId = 2, server = ChainProxy(remarks = "Chain", proxyServerIds = members))
}

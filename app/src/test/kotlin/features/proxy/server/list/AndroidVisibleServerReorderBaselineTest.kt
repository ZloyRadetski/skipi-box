// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import app.ProxyServerState
import app.skipi.app.home.moveProxyHomeItem
import features.proxy.server.model.VLESS
import org.junit.Test
import kotlin.test.assertEquals

class AndroidVisibleServerReorderBaselineTest {
    @Test
    fun visibleNeighborMovesByIdInTheWholeCatalog() {
        val firstInGroupA = server(id = 1, groupId = 10, remarks = "A first")
        val onlyVisibleGroupB = server(id = 2, groupId = 20, remarks = "B")
        val secondInGroupA = server(id = 3, groupId = 10, remarks = "A second")
        val latestCatalog = listOf(firstInGroupA, onlyVisibleGroupB, secondInGroupA)

        // The UI displays the selected group A rows in this order, so moving 1 down targets ID 3.
        val orderedVisibleIds = listOf(1, 3)
        val sourceIndex = orderedVisibleIds.indexOf(1)
        val targetId = orderedVisibleIds[sourceIndex + 1]

        val reordered = moveProxyHomeItem(items = latestCatalog, fromId = 1, toId = targetId, idOf = ProxyServerState::id)

        assertEquals(listOf(2, 3, 1), reordered.map(ProxyServerState::id))
        assertEquals(listOf(onlyVisibleGroupB, secondInGroupA, firstInGroupA), reordered)
    }

    private fun server(id: Int, groupId: Int, remarks: String) = ProxyServerState(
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

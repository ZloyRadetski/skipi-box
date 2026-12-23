// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data.backup

import app.AppState
import app.ProxyServerState
import features.proxy.server.model.ChainProxy
import features.subscription.DefaultSubscriptionGroupId
import kotlin.test.Test
import kotlin.test.assertTrue

/** A chain keeps the ID of a missing hop, so no later server may receive that ID. */
class ChainMemberIdBackupTest {
    @Test
    fun aRestoreKeepsTheIdCounterAboveAMissingChainMember() {
        val chain = ProxyServerState(
            id = 1,
            groupId = DefaultSubscriptionGroupId,
            server = ChainProxy(remarks = "Chain", proxyServerIds = listOf(50, 51)),
        )
        val backup = AppState(proxyServers = listOf(chain), selectedProxyServerId = 1)
            .toAppBackupFile(createdAtMillis = 0L, appVersionName = "1.0", appVersionCode = 1)

        val restored = backup.toRestorePreview().restoredState

        assertTrue(restored.nextProxyServerId > 51, "next id was ${restored.nextProxyServerId}")
    }
}

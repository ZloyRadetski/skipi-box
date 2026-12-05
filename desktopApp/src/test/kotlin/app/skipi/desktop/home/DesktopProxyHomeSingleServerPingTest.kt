// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.home.ProxyHomeEffect
import kotlinx.coroutines.Job
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopProxyHomeSingleServerPingTest {
    private val launched = mutableListOf<List<String>>()

    private val coordinator = DesktopProxyHomeLatencyCoordinator(
        getAllTargets = { listOf("1", "2", "3") },
        targetId = { it },
        getGroupMemberIds = { null },
        // Something is being measured already.
        isHostBusy = { true },
        launchTest = { targets, _ -> launched += targets; Job() },
        onCancel = {},
    )

    @Test
    fun anotherServerCanBePingedWhileOneIsStillBeingMeasured() {
        assertTrue(coordinator.testServer("1").isSuccess)
        assertTrue(coordinator.testServer("2").isSuccess)
        assertEquals(listOf(listOf("1"), listOf("2")), launched)
    }

    @Test
    fun bulkPingStillRunsOneAtATime() {
        assertTrue(coordinator.testVisibleServers(listOf("1", "2")).isFailure)
        assertEquals(emptyList(), launched)
    }

    @Test
    fun theRowPingGoesToTheSingleServerPath() {
        val singles = mutableListOf<String>()
        val bulk = mutableListOf<List<String>>()
        val context = DesktopProxyHomeEffectContext(
            decodedServers = emptyList(),
            onMeasureServers = {},
            onTestServer = { singles += it; Result.success(Unit) },
            onTestVisibleServers = { bulk += it; Result.success(Unit) },
        )

        assertTrue(context.handle(ProxyHomeEffect.TestServer("31")).isSuccess)

        assertEquals(listOf("31"), singles)
        assertEquals(emptyList(), bulk)
    }
}

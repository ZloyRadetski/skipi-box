// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import app.ProxyServerLatencyTesting
import app.ProxyServerState
import app.modes.ProxyServerListSortLatency
import app.modes.ProxyServerListSortName
import app.modes.ProxyServerListSortProtocol
import features.proxy.server.model.Custom
import features.proxy.server.model.VLESS
import kotlin.test.Test
import kotlin.test.assertEquals

class ProxyServerListSortTest {
    private val servers = listOf(
        ProxyServerState(id = 1, groupId = 1, server = VLESS(remarks = "delta", server = "d.example.com", port = "443"), latency = "120 ms"),
        ProxyServerState(id = 2, groupId = 1, server = custom("Bravo"), latency = ProxyServerLatencyTesting),
        // A blank name is sorted by the protocol text, which for raw JSON is "JSON (VLESS)".
        ProxyServerState(id = 3, groupId = 1, server = custom(""), latency = "45 ms"),
        ProxyServerState(id = 4, groupId = 1, server = VLESS(remarks = "alpha", server = "a.example.com", port = "443"), latency = "Timeout"),
        ProxyServerState(id = 5, groupId = 1, server = custom("charlie"), latency = ""),
    )

    @Test
    fun sortsByNameIgnoringCaseAndUsesTheProtocolForBlankNames() {
        assertEquals(listOf(4, 2, 5, 1, 3), servers.sortedForProxyServerList(ProxyServerListSortName).map { it.id })
    }

    @Test
    fun sortsByProtocolThenName() {
        assertEquals(listOf(2, 5, 3, 4, 1), servers.sortedForProxyServerList(ProxyServerListSortProtocol).map { it.id })
    }

    @Test
    fun sortsByLatencyWithRunningTestsAfterNumbersAndFailuresLast() {
        // Numbers first, then the running test, then failed or never tested (by name).
        assertEquals(listOf(3, 1, 2, 4, 5), servers.sortedForProxyServerList(ProxyServerListSortLatency).map { it.id })
    }

    @Test
    fun anUnknownSortKeepsTheOrder() {
        assertEquals(servers, servers.sortedForProxyServerList(-1))
    }

    private fun custom(remarks: String) = Custom(
        remarks = remarks,
        configJson = """{"outbounds":[{"tag":"proxy","protocol":"vless","settings":{"address":"c.example.com","port":443}}]}""",
    )
}

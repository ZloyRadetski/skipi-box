// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import app.ProxyServerLatencyTesting
import app.ProxyServerState
import app.modes.ProxyServerListSortLatency
import app.modes.ProxyServerListSortName
import app.modes.ProxyServerListSortProtocol
import features.proxy.server.model.displayRemarks

fun List<ProxyServerState>.sortedForProxyServerList(
    sort: Int,
): List<ProxyServerState> {
    // Keys are computed once per server, not on every comparison: a raw JSON server parses its config for them.
    return when (sort) {
        ProxyServerListSortName -> sortedByKeys(
            key = { server -> server.displaySortTitle() },
            comparator = compareBy(String.CASE_INSENSITIVE_ORDER) { title -> title },
        )
        ProxyServerListSortProtocol -> sortedByKeys(
            key = { server ->
                val info = server.server.getInfo()
                info.protocol to info.remarks.ifBlank { info.protocol }
            },
            comparator = compareBy<Pair<String, String>, String>(String.CASE_INSENSITIVE_ORDER) { it.first }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.second },
        )
        ProxyServerListSortLatency -> sortedByKeys(
            key = { server -> server.latency.proxyServerListLatencySortKey() to server.displaySortTitle() },
            comparator = compareBy<Pair<Int, String>> { it.first }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.second },
        )
        else -> this
    }
}

private inline fun <K> List<ProxyServerState>.sortedByKeys(
    key: (ProxyServerState) -> K,
    comparator: Comparator<K>,
): List<ProxyServerState> {
    return map { server -> key(server) to server }
        .sortedWith(compareBy(comparator) { pair -> pair.first })
        .map { it.second }
}

private fun ProxyServerState.displaySortTitle(): String {
    return server.displayRemarks().ifBlank { server.getInfo().protocol }
}

private fun String.proxyServerListLatencySortKey(): Int {
    val trimmed = trim()
    if (this == ProxyServerLatencyTesting) return Int.MAX_VALUE - 2
    if (trimmed.isBlank() || isLatencyFailureText(trimmed)) {
        return Int.MAX_VALUE - 1
    }
    val number = latencyNumberRegex.find(trimmed)?.value?.toIntOrNull()
    return number ?: (Int.MAX_VALUE - 1)
}

private val latencyNumberRegex = Regex("""\d+""")

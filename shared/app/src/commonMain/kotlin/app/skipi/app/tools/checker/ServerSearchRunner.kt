// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Host-owned measurement of one web address through one server, whether or not it is the connected one. It only
 * tells whether an answer came and how fast: milliseconds, or null when nothing came.
 */
fun interface ServerUrlProbe {
    suspend fun delayMillis(serverId: Int, url: String): Long?
}

/** What a found server must open. */
data class SearchTarget(val id: String, val title: String, val url: String)

sealed interface SearchOutcome {
    /** Everything opened; [millis] is the server's own delay. */
    data class Fits(val millis: Long) : SearchOutcome

    /** The server works, but not for the targets with these ids. */
    data class Misses(val missing: List<String>) : SearchOutcome

    /** The server itself did not answer. */
    data object NoAnswer : SearchOutcome
}

data class ServerSearchResult(val serverId: Int, val outcome: SearchOutcome)

/** Finds the servers through which every target opens. */
class ServerSearchRunner(
    private val probe: ServerUrlProbe,
    /** An address any working server opens; a server that fails it is not asked further. */
    private val connectivityUrl: String,
    // Each server asks its targets at once, so this many servers are under way together.
    private val parallelism: Int = 8,
) {
    suspend fun run(serverIds: List<Int>, targets: List<SearchTarget>, onResult: (ServerSearchResult) -> Unit) = coroutineScope {
        val permits = Semaphore(parallelism)
        for (serverId in serverIds) {
            launch {
                val outcome = permits.withPermit { check(serverId, targets) }
                onResult(ServerSearchResult(serverId, outcome))
            }
        }
    }

    private suspend fun check(serverId: Int, targets: List<SearchTarget>): SearchOutcome {
        val delay = ask(serverId, connectivityUrl) ?: return SearchOutcome.NoAnswer
        val answered = coroutineScope { targets.map { target -> async { ask(serverId, target.url) != null } }.awaitAll() }
        val missing = targets.filterIndexed { index, _ -> !answered[index] }.map { it.id }
        return if (missing.isEmpty()) SearchOutcome.Fits(delay) else SearchOutcome.Misses(missing)
    }

    // Through a server some connections hang at random: one more try before a miss is counted.
    private suspend fun ask(serverId: Int, url: String): Long? =
        probe.delayMillis(serverId, url) ?: probe.delayMillis(serverId, url)
}

/** Search results the way the screen lists them: fitting servers fastest first, then the rest. */
data class ServerSearchGroups(
    val fits: List<ServerSearchResult>,
    val misses: List<ServerSearchResult>,
    val silent: List<ServerSearchResult>,
) {
    companion object {
        fun of(results: List<ServerSearchResult>) = ServerSearchGroups(
            fits = results.filter { it.outcome is SearchOutcome.Fits }.sortedBy { (it.outcome as SearchOutcome.Fits).millis },
            misses = results.filter { it.outcome is SearchOutcome.Misses },
            silent = results.filter { it.outcome == SearchOutcome.NoAnswer },
        )
    }
}

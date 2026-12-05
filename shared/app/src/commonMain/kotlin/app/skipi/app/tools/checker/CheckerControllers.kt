// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CheckProgress(val done: Int, val total: Int)

data class ConnectionCheckState(
    val running: Boolean = false,
    val progress: CheckProgress? = null,
    /** The last finished check; kept while the next one runs, so the screen does not go blank. */
    val report: ConnectionReport? = null,
    val failure: String? = null,
)

/**
 * One check of the current connection at a time. Like the other diagnostics controllers it is created by the host
 * and kept for the whole app, so a check and its result survive the screen; only the current run may publish.
 */
class ConnectionCheckController(
    private val scope: CoroutineScope,
    private val check: suspend (onProgress: (done: Int, total: Int) -> Unit) -> ConnectionReport,
) {
    private val mutableState = MutableStateFlow(ConnectionCheckState())
    val state: StateFlow<ConnectionCheckState> = mutableState.asStateFlow()
    private var job: Job? = null
    private var currentRun = 0

    fun start() {
        job?.cancel()
        val run = ++currentRun
        fun publish(transform: (ConnectionCheckState) -> ConnectionCheckState) {
            if (run == currentRun) mutableState.update(transform)
        }
        mutableState.update { it.copy(running = true, progress = null, failure = null) }
        job = scope.launch {
            try {
                val report = check { done, total -> publish { it.copy(progress = CheckProgress(done, total)) } }
                publish { it.copy(report = report) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                publish { it.copy(failure = error.message ?: error::class.simpleName.orEmpty()) }
            } finally {
                publish { it.copy(running = false, progress = null) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        currentRun++
        mutableState.update { it.copy(running = false, progress = null) }
    }
}

data class ServerSearchState(
    val running: Boolean = false,
    val targets: List<SearchTarget> = emptyList(),
    val total: Int = 0,
    val results: List<ServerSearchResult> = emptyList(),
)

/** One server search at a time; results appear as each server is checked, and stopping keeps them. */
class ServerSearchController(
    private val scope: CoroutineScope,
    private val search: suspend (
        serverIds: List<Int>,
        targets: List<SearchTarget>,
        onResult: (ServerSearchResult) -> Unit,
    ) -> Unit,
) {
    private val mutableState = MutableStateFlow(ServerSearchState())
    val state: StateFlow<ServerSearchState> = mutableState.asStateFlow()
    private var job: Job? = null
    private var currentRun = 0

    fun start(serverIds: List<Int>, targets: List<SearchTarget>) {
        job?.cancel()
        val run = ++currentRun
        fun publish(transform: (ServerSearchState) -> ServerSearchState) {
            if (run == currentRun) mutableState.update(transform)
        }
        mutableState.value = ServerSearchState(running = true, targets = targets, total = serverIds.size)
        job = scope.launch {
            try {
                search(serverIds, targets) { result -> publish { it.copy(results = it.results + result) } }
            } finally {
                publish { it.copy(running = false) }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        currentRun++
        mutableState.update { it.copy(running = false) }
    }

    /** Forgets the last search, back to choosing what to look for. */
    fun clear() {
        stop()
        mutableState.value = ServerSearchState()
    }
}

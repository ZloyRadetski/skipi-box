// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data.repository

import app.AppState
import app.ProxyServerState
import app.skipi.app.store.AppStateStore
import features.proxy.server.model.HTTP
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.test.assertEquals
import org.junit.Test

class AndroidRepositoryListMappingWorkTest {
    private class CountingList<T>(private val items: List<T>) : AbstractList<T>() {
        var reads = 0
        override val size: Int get() = items.size
        override fun get(index: Int): T {
            reads++
            return items[index]
        }
    }

    private class FakeStore(initial: AppState) : AppStateStore {
        private val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<AppState> = mutableState
        override val currentState: AppState get() = mutableState.value
        override fun update(transform: (AppState) -> AppState) {
            mutableState.value = transform(mutableState.value)
        }
        override fun update(persist: Boolean, transform: (AppState) -> AppState) = update(transform)
    }

    private fun server(id: Int) = ProxyServerState(id = id, server = HTTP(server = "node$id.example.com"), groupId = 1)

    @Test
    fun serversAreMappedAgainOnlyWhenTheListIsAnotherOne() {
        val first = CountingList(listOf(server(1), server(2)))
        val store = FakeStore(AppState(proxyServers = first))
        val scope = CoroutineScope(Dispatchers.Unconfined)
        try {
            val repository = AndroidProxyServerRepository(store, scope)
            assertEquals(listOf(1, 2), repository.servers.value.map { it.id })
            val reads = first.reads

            store.update { it.copy(enableHaptics = !it.enableHaptics) }
            store.update { it.copy(proxyRunning = !it.proxyRunning) }

            assertEquals(reads, first.reads)

            store.update { it.copy(proxyServers = listOf(server(3))) }
            assertEquals(listOf(3), repository.servers.value.map { it.id })
        } finally {
            scope.cancel()
        }
    }
}

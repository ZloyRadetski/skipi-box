// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals

class ProxyHomeServerPinTest {
    private val effects = mutableListOf<ProxyHomeEffect>()

    private fun server(id: String, title: String, pinned: Boolean = false) = ProxyServerSummary(
        id = id, title = title, address = "$id.example:443", protocol = "vless", groupId = "a", pinned = pinned,
    )

    private val servers = listOf(
        server("1", "Delta"),
        server("2", "Charlie", pinned = true),
        server("3", "Alpha"),
        server("4", "Bravo", pinned = true),
    )

    private fun store(sortMode: ProxyHomeSortMode = ProxyHomeSortMode.Default) = ProxyHomeStore(
        initialInput = ProxyHomeInput(
            groups = listOf(ProxyGroupSummary(id = "a", title = "a", serverCount = 4, enabled = true)),
            servers = servers,
            sortMode = sortMode,
            availableActions = setOf(ProxyHomeActionId.PinServer),
        ),
        scope = CoroutineScope(Dispatchers.Unconfined),
        effectHandler = ProxyHomeEffectHandler { effect ->
            effects += effect
            Result.success(Unit)
        },
    )

    private fun shown(store: ProxyHomeStore) = store.uiState.value.pages.single().servers.map { it.id }

    @Test
    fun pinnedServersComeFirstKeepingTheStoredOrder() {
        val store = store()
        assertEquals(listOf("2", "4", "1", "3"), shown(store))
        assertEquals(listOf("2", "4", "1", "3"), store.uiState.value.servers.map { it.id })
    }

    @Test
    fun pinnedServersStayFirstWhenSorted() {
        assertEquals(listOf("4", "2", "3", "1"), shown(store(ProxyHomeSortMode.Name)))
    }

    @Test
    fun severalMarkedServersArePinnedAtOnceAndSelectionEnds() {
        val store = store()
        store.dispatch(ProxyHomeAction.ToggleServerMark("1"))
        store.dispatch(ProxyHomeAction.ToggleServerMark("3"))
        store.dispatch(ProxyHomeAction.SetServersPinned(listOf("1", "3", "1"), pinned = true))
        assertEquals(listOf<ProxyHomeEffect>(ProxyHomeEffect.SetServersPinned(listOf("1", "3"), true)), effects)
        assertEquals(emptySet(), store.uiState.value.markedServerIds)
    }

    @Test
    fun aServerDoesNotMoveAcrossThePinnedBoundary() {
        val visible = listOf(2, 4, 1, 3)
        val pinned = setOf(2, 4)
        val sort = ProxyHomeSortMode.Default
        assertEquals(ProxyHomeServerMove.OutOfRange, resolveProxyHomeServerStep(sort, visible, 1, -1, pinned))
        assertEquals(ProxyHomeServerMove.OutOfRange, resolveProxyHomeServerDrag(sort, visible, 1, 2, pinned))
        assertEquals(ProxyHomeServerMove.Swap(4, 2), resolveProxyHomeServerStep(sort, visible, 4, -1, pinned))
        assertEquals(ProxyHomeServerMove.Swap(1, 3), resolveProxyHomeServerDrag(sort, visible, 1, 3, pinned))
    }
}

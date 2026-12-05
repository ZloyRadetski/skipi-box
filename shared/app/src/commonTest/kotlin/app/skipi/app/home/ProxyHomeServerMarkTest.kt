// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals

class ProxyHomeServerMarkTest {
    private val effects = mutableListOf<ProxyHomeEffect>()

    private fun server(id: String, group: String, title: String = id) =
        ProxyServerSummary(id = id, title = title, address = "$id.example:443", protocol = "vless", groupId = group)

    private fun group(id: String) = ProxyGroupSummary(id = id, title = id, serverCount = 2, enabled = true)

    private val input = ProxyHomeInput(
        groups = listOf(group("a"), group("b")),
        servers = listOf(server("1", "a", "Berlin"), server("2", "a", "Paris"), server("3", "b")),
        availableActions = setOf(ProxyHomeActionId.DeleteServer, ProxyHomeActionId.TestVisibleServers),
    )

    private fun store() = ProxyHomeStore(
        initialInput = input,
        scope = CoroutineScope(Dispatchers.Unconfined),
        effectHandler = ProxyHomeEffectHandler { effect ->
            effects += effect
            Result.success(Unit)
        },
    )

    @Test
    fun togglingMarksAndUnmarksWithoutTouchingTheHost() {
        val store = store()
        store.dispatch(ProxyHomeAction.ToggleServerMark("1"))
        store.dispatch(ProxyHomeAction.ToggleServerMark("2"))
        assertEquals(setOf("1", "2"), store.uiState.value.markedServerIds)
        store.dispatch(ProxyHomeAction.ToggleServerMark("1"))
        assertEquals(setOf("2"), store.uiState.value.markedServerIds)
        assertEquals(emptyList(), effects)
    }

    @Test
    fun unknownServersAreNotMarked() {
        val store = store()
        store.dispatch(ProxyHomeAction.ToggleServerMark("99"))
        assertEquals(emptySet(), store.uiState.value.markedServerIds)
    }

    @Test
    fun markAllTakesTheServersShownOnTheCurrentPageAndKeepsEarlierMarks() {
        val store = store()
        store.dispatch(ProxyHomeAction.SelectGroup("a"))
        store.dispatch(ProxyHomeAction.ToggleServerMark("2"))
        store.dispatch(ProxyHomeAction.SetSearchQuery("Berlin"))
        store.dispatch(ProxyHomeAction.MarkAllServers)
        assertEquals(setOf("1", "2"), store.uiState.value.markedServerIds)
        store.dispatch(ProxyHomeAction.ClearServerMarks)
        assertEquals(emptySet(), store.uiState.value.markedServerIds)
    }

    @Test
    fun changingTheGroupClearsMarksButReselectingItDoesNot() {
        val store = store()
        store.dispatch(ProxyHomeAction.SelectGroup("a"))
        store.dispatch(ProxyHomeAction.ToggleServerMark("1"))
        store.dispatch(ProxyHomeAction.SelectGroup("a"))
        assertEquals(setOf("1"), store.uiState.value.markedServerIds)
        store.dispatch(ProxyHomeAction.SelectGroup("b"))
        assertEquals(emptySet(), store.uiState.value.markedServerIds)
    }

    @Test
    fun serversThatDisappearFromTheHostAreUnmarked() {
        val store = store()
        store.dispatch(ProxyHomeAction.ToggleServerMark("1"))
        store.dispatch(ProxyHomeAction.ToggleServerMark("2"))
        store.updateInput(input.copy(servers = input.servers.filterNot { it.id == "1" }))
        assertEquals(setOf("2"), store.uiState.value.markedServerIds)
    }

    @Test
    fun deletingSelectedServersSendsOneEffectAndEndsSelection() {
        val store = store()
        store.dispatch(ProxyHomeAction.ToggleServerMark("1"))
        store.dispatch(ProxyHomeAction.ToggleServerMark("2"))
        store.dispatch(ProxyHomeAction.DeleteServers(listOf("1", "2", "1")))
        assertEquals(listOf<ProxyHomeEffect>(ProxyHomeEffect.DeleteServers(listOf("1", "2"))), effects)
        assertEquals(emptySet(), store.uiState.value.markedServerIds)
    }

    @Test
    fun deletionWithoutTheCapabilityKeepsTheSelection() {
        val store = store()
        store.updateInput(input.copy(availableActions = emptySet()))
        store.dispatch(ProxyHomeAction.ToggleServerMark("1"))
        store.dispatch(ProxyHomeAction.DeleteServers(listOf("1")))
        assertEquals(emptyList(), effects)
        assertEquals(setOf("1"), store.uiState.value.markedServerIds)
    }
}

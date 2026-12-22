// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals

/** The group open when the app was closed is the one shown when it opens again. */
class ProxyHomeLastGroupTest {
    private val saved = mutableListOf<String>()

    @Test
    fun theLastGroupComesBackWhenTheGroupsAreLoadedLater() {
        // Android starts with settings only: the built-in group is there, the subscriptions arrive from Room.
        val store = store(input("local"), lastGroupId = "sub-5", presentation = ProxyHomePresentation(selectedGroupId = "local"))
        assertEquals("local", store.uiState.value.selectedGroupId)

        store.updateInput(input("local", "sub-1", "sub-5"))

        assertEquals("sub-5", store.uiState.value.selectedGroupId)
        assertEquals(emptyList(), saved)
    }

    @Test
    fun theLastGroupWinsOverTheSelectedServersGroupAtOnce() {
        val store = store(input("local", "sub-1", "sub-5", selectedServerGroup = "sub-1"), lastGroupId = "sub-5")

        assertEquals("sub-5", store.uiState.value.selectedGroupId)
    }

    @Test
    fun aGroupChosenBeforeTheListsLoadedStays() {
        val store = store(input("local", "sub-1"), lastGroupId = "sub-5")
        store.dispatch(ProxyHomeAction.SelectGroup("sub-1"))

        store.updateInput(input("local", "sub-1", "sub-5"))

        assertEquals("sub-1", store.uiState.value.selectedGroupId)
        assertEquals(listOf("sub-1"), saved)
    }

    @Test
    fun theRestoredGroupIsAppliedOnlyOnce() {
        val store = store(input("local", "sub-5"), lastGroupId = "sub-5")
        store.dispatch(ProxyHomeAction.SelectGroup("local"))
        store.updateInput(input("local", "sub-5", "sub-6"))

        assertEquals("local", store.uiState.value.selectedGroupId)
    }

    @Test
    fun withoutASavedOrWithADeletedGroupTheSelectedServersGroupOpens() {
        listOf(null, "deleted").forEach { last ->
            val store = store(input("local"), lastGroupId = last)
            store.updateInput(input("local", "sub-1", "sub-5", selectedServerGroup = "sub-5"))
            assertEquals("sub-5", store.uiState.value.selectedGroupId, "last=$last")
        }
    }

    @Test
    fun onlyAGroupThatExistsIsSaved() {
        val store = store(input("local", "sub-1"), lastGroupId = null)
        store.dispatch(ProxyHomeAction.SelectGroup("gone"))
        store.dispatch(ProxyHomeAction.SelectGroup("sub-1"))
        assertEquals(listOf("sub-1"), saved)
    }

    private fun store(
        input: ProxyHomeInput,
        lastGroupId: String?,
        presentation: ProxyHomePresentation = ProxyHomePresentation(),
    ) = ProxyHomeStore(
        initialInput = input,
        initialPresentation = presentation,
        scope = CoroutineScope(Dispatchers.Unconfined),
        effectHandler = ProxyHomeEffectHandler { Result.success(Unit) },
        lastGroupId = lastGroupId,
        onGroupSelected = { saved += it },
    )

    private fun input(vararg groupIds: String, selectedServerGroup: String? = null) = ProxyHomeInput(
        selectedServerId = "server",
        servers = listOfNotNull(
            selectedServerGroup?.let {
                ProxyServerSummary(id = "server", title = "S", address = "s.example", protocol = "vless", groupId = it)
            },
        ),
        groups = groupIds.map { id ->
            ProxyGroupSummary(
                id = id,
                title = id,
                serverCount = 0,
                enabled = true,
                serverIds = if (id == selectedServerGroup) setOf("server") else emptySet(),
                kind = ProxyHomeGroupKind.Subscription,
            )
        },
    )
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import features.subscription.SubscriptionSection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProxyHomeSectionStoreTest {
    private val servers = listOf(
        ProxyServerSummary(id = "1", title = "Турция", address = "a", protocol = "vless", groupId = "sub"),
        ProxyServerSummary(id = "2", title = "YT DE", address = "b", protocol = "vless", groupId = "sub"),
        ProxyServerSummary(id = "3", title = "YT NL", address = "c", protocol = "vless", groupId = "other"),
    )
    private val youtube = SubscriptionSection(id = "yt", title = "YouTube", servers = listOf("YT *"))
    private val input = ProxyHomeInput(
        servers = servers,
        groups = listOf(
            ProxyGroupSummary(id = "sub", title = "Sub", serverCount = 2, enabled = true, sections = listOf(youtube)),
            ProxyGroupSummary(id = "other", title = "Other", serverCount = 1, enabled = true),
        ),
    )

    @Test
    fun aPageLaysOutItsOwnGroupsSectionsOnly() {
        val store = ProxyHomeStore(initialInput = input, scope = CoroutineScope(Dispatchers.Unconfined), effectHandler = NoEffects)

        val pages = store.uiState.value.pages.associateBy { it.group.id }

        assertEquals(listOf("1"), pages.getValue("sub").serverSections?.ungrouped?.map { it.id })
        assertEquals(listOf("2"), pages.getValue("sub").serverSections?.sections?.single()?.servers?.map { it.id })
        assertNull(pages.getValue("other").serverSections)
    }

    @Test
    fun toggleSectionOpensAndClosesItOnItsPage() {
        val store = ProxyHomeStore(initialInput = input, scope = CoroutineScope(Dispatchers.Unconfined), effectHandler = NoEffects)
        fun expanded() = store.uiState.value.pages.single { it.group.id == "sub" }.serverSections!!.sections.single().expanded

        assertEquals(false, expanded())
        store.dispatch(ProxyHomeAction.ToggleSection(groupId = "sub", sectionId = "yt"))
        assertEquals(true, expanded())
        store.dispatch(ProxyHomeAction.ToggleSection(groupId = "sub", sectionId = "yt"))
        assertEquals(false, expanded())
    }

    @Test
    fun savingSectionEditsReachesTheHostWhenItCanKeepThem() {
        val effects = mutableListOf<ProxyHomeEffect>()
        val recording = ProxyHomeEffectHandler { effect -> effects += effect; Result.success(Unit) }
        val edits = features.subscription.SubscriptionSectionEdits(hidden = setOf("yt"))
        val able = ProxyHomeStore(
            initialInput = input.copy(availableActions = setOf(ProxyHomeActionId.EditSections)),
            scope = CoroutineScope(Dispatchers.Unconfined),
            effectHandler = recording,
        )
        val unable = ProxyHomeStore(initialInput = input, scope = CoroutineScope(Dispatchers.Unconfined), effectHandler = recording)

        able.dispatch(ProxyHomeAction.SetSectionEdits(groupId = "sub", edits = edits))
        unable.dispatch(ProxyHomeAction.SetSectionEdits(groupId = "sub", edits = edits))

        assertEquals(listOf<ProxyHomeEffect>(ProxyHomeEffect.SetSectionEdits(groupId = "sub", edits = edits)), effects)
    }

    @Test
    fun openingOrClosingASectionIsKeptWithTheSubscriptionWhenTheHostCanKeepIt() {
        val effects = mutableListOf<ProxyHomeEffect>()
        val recording = ProxyHomeEffectHandler { effect -> effects += effect; Result.success(Unit) }
        val gov = SubscriptionSection(id = "gov", title = "Gov", collapsed = false, servers = listOf("Турция"))
        val saved = features.subscription.SubscriptionSectionEdits(hidden = setOf("old"))
        val store = ProxyHomeStore(
            initialInput = input.copy(
                availableActions = setOf(ProxyHomeActionId.EditSections),
                groups = listOf(input.groups[0].copy(sections = listOf(youtube, gov), sectionEdits = saved), input.groups[1]),
            ),
            scope = CoroutineScope(Dispatchers.Unconfined),
            effectHandler = recording,
        )
        fun expanded() = store.uiState.value.pages.single { it.group.id == "sub" }.serverSections!!.sections.map { it.expanded }

        store.dispatch(ProxyHomeAction.ToggleSection(groupId = "sub", sectionId = "yt"))
        // The host has not sent the saved edits back yet: the second toggle must not lose the first.
        store.dispatch(ProxyHomeAction.ToggleSection(groupId = "sub", sectionId = "gov"))

        assertEquals(listOf(true, false), expanded())
        assertEquals(
            listOf<ProxyHomeEffect>(
                ProxyHomeEffect.SetSectionEdits("sub", saved.copy(expanded = mapOf("yt" to true))),
                ProxyHomeEffect.SetSectionEdits("sub", saved.copy(expanded = mapOf("yt" to true, "gov" to false))),
            ),
            effects,
        )
    }

    @Test
    fun aSavedOpenStateShowsAfterARestart() {
        val group = input.groups[0].copy(sectionEdits = features.subscription.SubscriptionSectionEdits(expanded = mapOf("yt" to true)))
        val store = ProxyHomeStore(
            initialInput = input.copy(groups = listOf(group, input.groups[1])),
            scope = CoroutineScope(Dispatchers.Unconfined),
            effectHandler = NoEffects,
        )

        assertEquals(true, store.uiState.value.pages.single { it.group.id == "sub" }.serverSections!!.sections.single().expanded)
    }

    @Test
    fun whileTheSubscriptionFollowsItsProviderTheUsersSectionChangesAreNotShown() {
        fun sectionIds(edits: features.subscription.SubscriptionSectionEdits): List<String>? {
            val group = input.groups[0].copy(sectionEdits = edits)
            val store = ProxyHomeStore(
                initialInput = input.copy(groups = listOf(group, input.groups[1])),
                scope = CoroutineScope(Dispatchers.Unconfined),
                effectHandler = NoEffects,
            )
            return store.uiState.value.pages.single { it.group.id == "sub" }.serverSections?.sections?.map { it.id }
        }
        val hidden = features.subscription.SubscriptionSectionEdits(hidden = setOf("yt"))

        assertEquals(listOf("yt"), sectionIds(hidden))
        assertNull(sectionIds(hidden.copy(followProvider = false)))
    }

    private val NoEffects = ProxyHomeEffectHandler { Result.success(Unit) }
}

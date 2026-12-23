// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.skipi.app.home.ProxyGroupSummary
import app.skipi.app.home.ProxyHomeActionId
import app.skipi.app.home.ProxyHomeImportSource
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.ProxyHomeUiState
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_add
import app.skipi.ui.resources.common_paste
import app.skipi.ui.resources.home_empty_hint
import app.skipi.ui.resources.home_empty_servers
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import platform.TunnelPhase
import platform.TunnelSnapshot

/** While the host is still reading its lists, an empty list does not mean there are no servers. */
class HomeListsLoadingTest {
    private fun text(resource: StringResource) = runBlocking { getString(resource) }

    private val nothing = ProxyHomeUiState(
        tunnelSnapshot = TunnelSnapshot(phase = TunnelPhase.Disconnected), selectedServerId = null, selectedServer = null,
        selectedServerTitle = "", activeProfileName = null, canToggleTunnel = false, tunnelBusy = false,
        groups = listOf(ProxyGroupSummary("g", "Group", 0, true)), selectedGroupId = "g", servers = emptyList(),
        subscription = null, isTestingLatency = false, searchQuery = "", isSearchVisible = false, searchEnabled = false,
        subscriptionSwipeEnabled = false, sortMode = ProxyHomeSortMode.entries.first(), runtimeOutboundMetric = null,
        statusMessage = null, isStatusError = false, localError = null,
        availableActions = setOf(ProxyHomeActionId.ImportServers, ProxyHomeActionId.AddSubscription),
        availableImportSources = ProxyHomeImportSource.entries.toSet(), availableCopyFormats = emptySet(),
        availableServerKinds = emptySet(), availableServerTools = emptySet(), busyActions = emptySet(),
        rejectedAction = null,
    )

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun anUnreadListShowsNeitherTheEmptyMessageNorItsButtonsAndTakesTheSameRoom() = runComposeUiTest {
        var loaded by mutableStateOf(false)
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                ProxyHomeScreenContent(state = nothing, onAction = {}, modifier = Modifier.size(400.dp, 800.dp), listsLoaded = loaded)
            }
        }
        val words = listOf(Res.string.home_empty_servers, Res.string.home_empty_hint, Res.string.common_paste, Res.string.common_add)
            .map(::text)

        words.forEach { onAllNodesWithText(it).assertCountEquals(0) }
        val reading = onNodeWithTag(HomeEmptyServerListTag).fetchSemanticsNode().boundsInRoot

        loaded = true
        waitForIdle()
        onAllNodesWithText(words[0]).assertCountEquals(1)
        onAllNodesWithText(words[2]).assertCountEquals(1)
        assertEquals(reading, onNodeWithTag(HomeEmptyServerListTag).fetchSemanticsNode().boundsInRoot)
    }
}

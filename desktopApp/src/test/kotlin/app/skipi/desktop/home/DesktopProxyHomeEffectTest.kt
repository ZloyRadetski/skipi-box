// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.home.ProxyHomeEffect
import app.skipi.app.home.ProxyHomeImportSource
import app.skipi.app.home.ProxyHomeAction
import app.skipi.app.home.ProxyHomeActionId
import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyHomeEffectHandler
import app.skipi.app.home.ProxyHomeInput
import app.skipi.app.home.ProxyHomeQrPayload
import app.skipi.app.home.ProxyHomeServerKind
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.ProxyHomeStore
import app.skipi.app.home.ProxyServerSummary
import app.skipi.ui.home.dialogs.SkipiAddSourceMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import features.proxy.server.model.VLESS
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.encodePersistedProxyServer
import platform.TunnelPhase

class DesktopProxyHomeEffectTest {
    @Test
    fun storeDispatchInvokesTunnelAndSelectionCallbacksOnceAndKeepsTunnelHostOwned() {
        var tunnelToggles = 0
        val selectedServerIds = mutableListOf<Int>()
        val effects = DesktopProxyHomeEffectContext(
            onToggleTunnel = { tunnelToggles += 1 },
            onSelectServer = { selectedServerIds += it },
        )
        val input = ProxyHomeInput(
            tunnelSnapshot = desktopProxyHomeTunnelSnapshot(running = true, connecting = true),
            canToggleTunnel = true,
            tunnelBusy = true,
            servers = listOf(
                ProxyServerSummary("37", "Server", "proxy.example", "http"),
            ),
            availableActions = setOf(ProxyHomeActionId.ToggleTunnel, ProxyHomeActionId.SelectServer),
        )
        val store = ProxyHomeStore(
            initialInput = input,
            scope = CoroutineScope(Dispatchers.Unconfined),
            effectHandler = ProxyHomeEffectHandler(effects::handle),
        )

        store.dispatch(ProxyHomeAction.ToggleTunnel)
        store.dispatch(ProxyHomeAction.SelectServer("37"))

        assertEquals(1, tunnelToggles)
        assertEquals(listOf(37), selectedServerIds)
        assertEquals(TunnelPhase.Connected, store.uiState.value.tunnelSnapshot.phase)
        assertTrue(store.uiState.value.tunnelBusy)

        store.updateInput(
            input.copy(
                tunnelSnapshot = desktopProxyHomeTunnelSnapshot(running = false, connecting = false),
                tunnelBusy = false,
            ),
        )
        assertEquals(TunnelPhase.Disconnected, store.uiState.value.tunnelSnapshot.phase)
        assertEquals(1, tunnelToggles)
    }

    @Test
    fun sectionEditsAreKeptForTheSubscriptionOfTheGroup() {
        val saved = mutableListOf<Pair<Int, features.subscription.SubscriptionSectionEdits>>()
        val edits = features.subscription.SubscriptionSectionEdits(hidden = setOf("yt"))
        val effects = DesktopProxyHomeEffectContext(onSetSectionEdits = { id, value -> saved += id to value })

        assertTrue(effects.handle(ProxyHomeEffect.SetSectionEdits("subscription:3", edits)).isSuccess)
        assertTrue(effects.handle(ProxyHomeEffect.SetSectionEdits("manual", edits)).isFailure)

        assertEquals(listOf(3 to edits), saved)
    }

    @Test
    fun selectingAlreadySelectedServerWhileCoreRunsDoesNotRequestReconnect() {
        val coreRunning = true
        var reconnectRequests = 0
        val effects = DesktopProxyHomeEffectContext(
            selectedServerId = 37,
            onSelectServer = { if (coreRunning) reconnectRequests += 1 },
        )

        assertTrue(effects.handle(ProxyHomeEffect.SelectServer("37")).isSuccess)

        assertEquals(0, reconnectRequests)
    }

    @Test
    fun snapshotUsesOnlyHostRunningAndConnectingValues() {
        assertEquals(
            TunnelPhase.Connected,
            desktopProxyHomeTunnelSnapshot(running = true, connecting = true).phase,
        )
        assertEquals(
            TunnelPhase.Connecting,
            desktopProxyHomeTunnelSnapshot(running = false, connecting = true).phase,
        )
        assertEquals(
            TunnelPhase.Disconnected,
            desktopProxyHomeTunnelSnapshot(running = false, connecting = false).phase,
        )
    }

    @Test
    fun sortEffectChangesOnlyTheHostPreferenceCallback() {
        val modes = mutableListOf<ProxyHomeSortMode>()
        val effects = DesktopProxyHomeEffectContext(onSetSortMode = { modes += it })

        assertTrue(effects.handle(ProxyHomeEffect.SetSort(ProxyHomeSortMode.Latency)).isSuccess)

        assertEquals(listOf(ProxyHomeSortMode.Latency), modes)
    }

    @Test
    fun refreshIsRejectedWhileAnUpdateRunsButTheGroupToggleStillUsesItsSharedOperation() {
        val refreshIds = mutableListOf<Int>()
        val enabledChanges = mutableListOf<Pair<Int, Boolean>>()
        val effects = DesktopProxyHomeEffectContext(
            subscriptions = listOf(DesktopStoredSubscription(id = 7, url = "https://example.com/sub")),
            updatingSubscription = true,
            onUpdateSubscriptionById = { refreshIds += it },
            onSetSubscriptionEnabled = { id, enabled ->
                enabledChanges += id to enabled
                Result.success(Unit)
            },
        )

        assertTrue(effects.handle(ProxyHomeEffect.RefreshSubscription("7")).isFailure)
        assertTrue(effects.handle(ProxyHomeEffect.ToggleSubscriptionEnabled("7")).isSuccess)

        assertEquals(emptyList(), refreshIds)
        assertEquals(listOf(7 to false), enabledChanges)
    }

    @Test
    fun refreshAllSubscriptionsIsAcceptedByTheDesktopHomeEffect() {
        val subscriptions = listOf(
            DesktopStoredSubscription(id = 1, url = "https://first.example.test/sub"),
            DesktopStoredSubscription(id = 2, url = "https://disabled.example.test/sub", enabled = false),
            DesktopStoredSubscription(id = 3, url = "  "),
        )
        val context = DesktopProxyHomeEffectContext(
            subscriptions = subscriptions,
            onRefreshAllSubscriptions = { Result.success(Unit) },
        )

        val result = context.handle(ProxyHomeEffect.RefreshAllSubscriptions)

        assertTrue(
            result.isSuccess,
            "Desktop Home should route batch refresh for eligible subscriptions instead of rejecting the effect: " +
                result.exceptionOrNull()?.message,
        )
    }

    @Test
    fun subscriptionPingPassesItsIdentityWithTheActualTestTargets() {
        val server = VLESS(remarks = "London", id = "l", server = "london.example", port = "443")
        val storedServer = DesktopStoredProxyServer(
            id = 31,
            serverJson = server.encodePersistedProxyServer(),
            subscriptionId = 7,
        )
        val subscription = DesktopStoredSubscription(id = 7, url = "https://example.com/sub", name = "Work")
        val library = DesktopServerLibrary(servers = listOf(storedServer))
        val catalog = DesktopProxyGroups.create(library, DesktopSubscriptionLibrary(listOf(subscription)))
        val dispatched = mutableListOf<Pair<Int, List<Int>>>()
        val effects = DesktopProxyHomeEffectContext(
            decodedServers = listOf(storedServer to server),
            groupCatalog = catalog,
            subscriptions = listOf(subscription),
            onPingSubscription = { subscriptionId, targets ->
                dispatched += subscriptionId to targets.map { (serverId, _) -> serverId }
            },
        )

        assertTrue(effects.handle(ProxyHomeEffect.PingSubscription("7")).isSuccess)

        assertEquals(listOf(7 to listOf(31)), dispatched)
    }

    @Test
    fun duplicateDesktopSubscriptionPingIsRejectedWhileTheSubscriptionIsBusy() {
        var starts = 0
        val effects = DesktopProxyHomeEffectContext(
            subscriptions = listOf(DesktopStoredSubscription(id = 7, url = "https://example.com/sub")),
            pingingSubscriptionIds = setOf(9),
            onPingSubscription = { _, _ -> starts += 1 },
        )

        assertTrue(effects.handle(ProxyHomeEffect.PingSubscription("7")).isFailure)

        assertEquals(0, starts)
    }

    @Test
    fun pressingTheHourglassOfASubscriptionBeingPingedCancelsThePing() {
        var starts = 0
        var cancels = 0
        val effects = DesktopProxyHomeEffectContext(
            subscriptions = listOf(DesktopStoredSubscription(id = 7, url = "https://example.com/sub")),
            pingingSubscriptionIds = setOf(7),
            onPingSubscription = { _, _ -> starts += 1 },
            onCancelLatencyTests = { cancels += 1 },
        )

        assertTrue(effects.handle(ProxyHomeEffect.PingSubscription("7")).isSuccess)

        assertEquals(0 to 1, starts to cancels)
    }

    @Test
    fun desktopImportDialogIsManualInputAndQrSourceIsRejected() {
        var dialogOpens = 0
        val effects = DesktopProxyHomeEffectContext(onOpenImportDialog = { dialogOpens += 1 })

        assertTrue(effects.handle(ProxyHomeEffect.ImportServers(ProxyHomeImportSource.ManualInput)).isSuccess)
        assertTrue(effects.handle(ProxyHomeEffect.ImportServers(ProxyHomeImportSource.QrCode)).isFailure)

        assertEquals(1, dialogOpens)
    }

    @Test
    fun typedServerAddDoesNotOpenTheServerLinkDialog() {
        val openedModes = mutableListOf<SkipiAddSourceMode>()
        val effects = DesktopProxyHomeEffectContext(onOpenAdd = { openedModes += it })

        assertTrue(effects.handle(ProxyHomeEffect.AddServer(ProxyHomeServerKind.Custom)).isSuccess)

        assertEquals(emptyList<SkipiAddSourceMode>(), openedModes)
    }

    @Test
    fun typedServerAddPassesEveryKindOnceToDraftCreationWithoutOpeningDialogs() {
        val requestedKinds = mutableListOf<ProxyHomeServerKind>()
        val openedModes = mutableListOf<SkipiAddSourceMode>()
        var importDialogOpens = 0
        val effects = DesktopProxyHomeEffectContext(
            onCreateServerDraft = { requestedKinds += it },
            onOpenAdd = { openedModes += it },
            onOpenImportDialog = { importDialogOpens += 1 },
        )
        val everyServerKind: List<ProxyHomeServerKind> = ProxyHomeServerKind.entries.toList()

        everyServerKind.forEach { kind ->
            assertTrue(effects.handle(ProxyHomeEffect.AddServer(kind)).isSuccess)
        }

        assertEquals(everyServerKind, requestedKinds)
        assertEquals(emptyList<SkipiAddSourceMode>(), openedModes)
        assertEquals(0, importDialogOpens)
    }

    @Test
    fun reorderServerInLibraryMovesToTargetIdAndPreservesMetadata() {
        val s1 = DesktopStoredProxyServer(id = 1, serverJson = "json1", subscriptionId = 10)
        val s2 = DesktopStoredProxyServer(id = 2, serverJson = "json2", subscriptionId = 20)
        val s3 = DesktopStoredProxyServer(id = 3, serverJson = "json3", subscriptionId = 10)
        val initial = listOf(s1, s2, s3)

        // Moving S1 to visible neighbor ID 3 uses the full catalog order, including S2.
        val reordered = reorderServerInLibrary(initial, fromServerId = 1, toServerId = 3)
        assertEquals(listOf(2, 3, 1), reordered.map { it.id })
        assertEquals(listOf("json2", "json3", "json1"), reordered.map { it.serverJson })
        assertEquals(listOf(20, 10, 10), reordered.map { it.subscriptionId })

        assertEquals(initial, reorderServerInLibrary(initial, fromServerId = 1, toServerId = 1))
        assertEquals(initial, reorderServerInLibrary(initial, fromServerId = 1, toServerId = 99))
        assertEquals(listOf(3, 1, 2), reorderServerInLibrary(initial, fromServerId = 3, toServerId = 1).map { it.id })
    }

    @Test
    fun moveGroupDispatchesCallbackOnceAndRejectsBuiltinsAndBoundaries() {
        val moves = mutableListOf<Pair<Int, Int>>()
        val subs = listOf(
            DesktopStoredSubscription(id = 10, url = "https://one.com"),
            DesktopStoredSubscription(id = 20, url = "https://two.com"),
        )
        val context = DesktopProxyHomeEffectContext(
            subscriptions = subs,
            onMoveGroup = { id, offset ->
                moves += (id to offset)
                Result.success(Unit)
            },
        )

        // Valid move
        assertTrue(context.handle(ProxyHomeEffect.MoveGroup("subscription:10", 1)).isSuccess)
        assertEquals(listOf(10 to 1), moves)

        // Built-in groups rejected
        assertTrue(context.handle(ProxyHomeEffect.MoveGroup("all", 1)).isFailure)
        assertTrue(context.handle(ProxyHomeEffect.MoveGroup("manual", 1)).isFailure)
        assertTrue(context.handle(ProxyHomeEffect.MoveGroup("auto-balancers", 1)).isFailure)

        // Boundary moves rejected cleanly
        assertTrue(context.handle(ProxyHomeEffect.MoveGroup("subscription:10", -1)).isFailure)
        assertTrue(context.handle(ProxyHomeEffect.MoveGroup("subscription:20", 1)).isFailure)
        assertEquals(1, moves.size) // no extra dispatches
    }

    @Test
    fun moveServerDispatchesOnlyDuringDefaultSortAndRejectsOtherSortModes() {
        val moves = mutableListOf<Pair<Int, Int>>()
        val s1 = DesktopStoredProxyServer(id = 1, serverJson = "{}", subscriptionId = null)
        val s2 = DesktopStoredProxyServer(id = 2, serverJson = "{}", subscriptionId = null)
        val servers = listOf(s1 to null, s2 to null)

        val defaultContext = DesktopProxyHomeEffectContext(
            decodedServers = servers,
            orderedVisibleServerIds = listOf(1, 2),
            sortMode = ProxyHomeSortMode.Default,
            onMoveServer = { fromServerId, toServerId ->
                moves += (fromServerId to toServerId)
                Result.success(Unit)
            },
        )
        assertTrue(defaultContext.handle(ProxyHomeEffect.MoveServer("1", 1)).isSuccess)
        assertEquals(listOf(1 to 2), moves)

        // Boundary rejection
        assertTrue(defaultContext.handle(ProxyHomeEffect.MoveServer("1", -1)).isFailure)
        assertTrue(defaultContext.handle(ProxyHomeEffect.MoveServer("2", 1)).isFailure)

        // Rejection during Name and Latency sort
        val nameContext = DesktopProxyHomeEffectContext(
            decodedServers = servers,
            orderedVisibleServerIds = listOf(1, 2),
            sortMode = ProxyHomeSortMode.Name,
            onMoveServer = { fromServerId, toServerId ->
                moves += (fromServerId to toServerId)
                Result.success(Unit)
            },
        )
        assertTrue(nameContext.handle(ProxyHomeEffect.MoveServer("1", 1)).isFailure)

        val latencyContext = DesktopProxyHomeEffectContext(
            decodedServers = servers,
            orderedVisibleServerIds = listOf(1, 2),
            sortMode = ProxyHomeSortMode.Latency,
            onMoveServer = { fromServerId, toServerId ->
                moves += (fromServerId to toServerId)
                Result.success(Unit)
            },
        )
        assertTrue(latencyContext.handle(ProxyHomeEffect.MoveServer("1", 1)).isFailure)
        assertEquals(1, moves.size) // no additional dispatches
    }

    @Test
    fun dragReorderPassesStableVisibleIdsAndRejectsHiddenIds() {
        val moves = mutableListOf<Pair<Int, Int>>()
        val context = DesktopProxyHomeEffectContext(
            // ID 2 is hidden by the current group/search filter between these visible servers.
            orderedVisibleServerIds = listOf(1, 3),
            sortMode = ProxyHomeSortMode.Default,
            onMoveServer = { fromServerId, toServerId ->
                moves += (fromServerId to toServerId)
                Result.success(Unit)
            },
        )

        assertTrue(context.handle(ProxyHomeEffect.ReorderServer("1", "3")).isSuccess)
        assertTrue(context.handle(ProxyHomeEffect.ReorderServer("1", "2")).isFailure)
        assertTrue(context.handle(ProxyHomeEffect.ReorderServer("2", "3")).isFailure)

        assertEquals(listOf(1 to 3), moves)
    }

    @Test
    fun showServerQrPresentsRemarksAndUrlTextForUrlProxy() {
        val server = VLESS(
            remarks = "QR server",
            id = "8b4a2b20-c533-4d13-a3e0-bb0a8d9eb9c6",
            server = "server.example",
            port = "443",
            encryption = "none",
        )
        val stored = DesktopStoredProxyServer(
            id = 31,
            serverJson = server.encodePersistedProxyServer(),
        )
        val payloads = mutableListOf<ProxyHomeQrPayload>()
        val context = DesktopProxyHomeEffectContext(
            decodedServers = listOf(stored to server),
            onShowServerQr = { payload ->
                payloads += payload
                Result.success(Unit)
            },
        )

        assertTrue(context.handle(ProxyHomeEffect.ShowServerQr("31")).isSuccess)
        assertTrue(context.handle(ProxyHomeEffect.CopyServer("31", ProxyHomeCopyFormat.QrCode)).isSuccess)

        assertEquals(
            listOf(
                ProxyHomeQrPayload(title = "QR server", text = server.getUrl()),
                ProxyHomeQrPayload(title = "QR server", text = server.getUrl()),
            ),
            payloads,
        )
    }

    @Test
    fun showServerQrRejectsMissingUndecodableAndNonUrlServers() {
        val storedVless = DesktopStoredProxyServer(
            id = 31,
            serverJson = "{ malformed",
        )
        val strategy = StrategyGroup(remarks = "Strategy")
        val storedStrategy = DesktopStoredProxyServer(
            id = 32,
            serverJson = strategy.encodePersistedProxyServer(),
        )
        var presentations = 0
        val context = DesktopProxyHomeEffectContext(
            decodedServers = listOf(
                storedVless to null,
                storedStrategy to strategy,
            ),
            onShowServerQr = {
                presentations += 1
                Result.success(Unit)
            },
        )

        assertTrue(context.handle(ProxyHomeEffect.ShowServerQr("999")).isFailure)
        assertTrue(context.handle(ProxyHomeEffect.ShowServerQr("31")).isFailure)
        assertTrue(context.handle(ProxyHomeEffect.ShowServerQr("32")).isFailure)

        assertEquals(0, presentations)
    }

    @Test
    fun editGroupDispatchesToUIAndRejectsBuiltins() {
        val openedGroups = mutableListOf<String?>()
        val subs = listOf(DesktopStoredSubscription(id = 5, url = "", name = "Manual Folder"))
        val context = DesktopProxyHomeEffectContext(
            subscriptions = subs,
            onOpenEditGroup = { openedGroups += it },
        )

        // EditGroup(null) opens dialog for new manual group
        assertTrue(context.handle(ProxyHomeEffect.EditGroup(null)).isSuccess)
        assertEquals(listOf<String?>(null), openedGroups)

        // EditGroup(id) for persisted group
        assertTrue(context.handle(ProxyHomeEffect.EditGroup("subscription:5")).isSuccess)
        assertEquals(listOf<String?>(null, "subscription:5"), openedGroups)

        // Built-ins rejected
        assertTrue(context.handle(ProxyHomeEffect.EditGroup("all")).isFailure)
        assertTrue(context.handle(ProxyHomeEffect.EditGroup("manual")).isFailure)
        assertTrue(context.handle(ProxyHomeEffect.EditGroup("auto-balancers")).isFailure)
    }

    @Test
    fun deleteGroupDispatchesConfirmOrDeleteAndRejectsBuiltins() {
        var confirmedId: Int? = null
        var directDeletedId: Int? = null
        val subs = listOf(DesktopStoredSubscription(id = 5, url = "", name = "Manual Folder"))

        val confirmContext = DesktopProxyHomeEffectContext(
            subscriptions = subs,
            confirmDeletion = true,
            onDeleteSubscriptionConfirm = { confirmedId = it },
            onDeleteSubscription = { directDeletedId = it },
        )
        assertTrue(confirmContext.handle(ProxyHomeEffect.DeleteGroup("subscription:5")).isSuccess)
        assertEquals(5, confirmedId)
        assertNull(directDeletedId)

        val directContext = DesktopProxyHomeEffectContext(
            subscriptions = subs,
            confirmDeletion = false,
            onDeleteSubscriptionConfirm = { confirmedId = it },
            onDeleteSubscription = { directDeletedId = it },
        )
        assertTrue(directContext.handle(ProxyHomeEffect.DeleteGroup("subscription:5")).isSuccess)
        assertEquals(5, directDeletedId)

        // Built-ins rejected
        assertTrue(confirmContext.handle(ProxyHomeEffect.DeleteGroup("all")).isFailure)
        assertTrue(confirmContext.handle(ProxyHomeEffect.DeleteGroup("manual")).isFailure)
    }

    @Test
    fun refreshSubscriptionRejectsBlankUrl() {
        val refreshIds = mutableListOf<Int>()
        val subs = listOf(
            DesktopStoredSubscription(id = 1, url = "", name = "Blank manual"),
            DesktopStoredSubscription(id = 2, url = "https://example.com/sub", name = "Real sub"),
        )
        val context = DesktopProxyHomeEffectContext(
            subscriptions = subs,
            onUpdateSubscriptionById = { refreshIds += it },
        )

        assertTrue(context.handle(ProxyHomeEffect.RefreshSubscription("1")).isFailure)
        assertEquals(emptyList(), refreshIds)

        assertTrue(context.handle(ProxyHomeEffect.RefreshSubscription("2")).isSuccess)
        assertEquals(listOf(2), refreshIds)
    }
}

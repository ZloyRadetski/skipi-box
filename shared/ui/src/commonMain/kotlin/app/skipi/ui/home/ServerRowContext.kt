// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import app.skipi.app.home.ProxyHomeActionId
import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyHomeDisplayOptions
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.ProxyServerSummary
import app.skipi.app.home.ProxyHomeUiState

/**
 * The few Home facts a server row depends on. Rows take this instead of the whole UI state, so a
 * latency update (which changes the state on every batch) no longer recomposes rows whose own
 * summary and context are unchanged.
 */
internal data class ServerRowContext(
    val sortMode: ProxyHomeSortMode,
    val searchQuery: String,
    val availableActions: Set<ProxyHomeActionId>,
    val busyActions: Set<ProxyHomeActionId>,
    val availableCopyFormats: Set<ProxyHomeCopyFormat>,
    val displayOptions: ProxyHomeDisplayOptions,
    val markedServerIds: Set<String> = emptySet(),
    /** The list is split into sections, so a server's place follows them rather than the user's order. */
    val sectionsShown: Boolean = false,
    /** The row belongs to a subscription whose sections the user may change. */
    val sectionsEditable: Boolean = false,
) {
    val selecting: Boolean get() = markedServerIds.isNotEmpty()

    fun canUse(actionId: ProxyHomeActionId): Boolean =
        canDispatchHomeAction(actionId, availableActions, busyActions)
}

internal fun ProxyHomeUiState.toServerRowContext() = ServerRowContext(
    sortMode = sortMode,
    searchQuery = searchQuery,
    availableActions = availableActions,
    busyActions = busyActions,
    availableCopyFormats = availableCopyFormats,
    displayOptions = displayOptions,
    markedServerIds = markedServerIds,
)

/**
 * The servers next to a row in its own part of a sectioned list, the ones its arrows trade places with: the servers
 * in no section, or one section's. Null at an end, and across the line between pinned servers and the rest.
 */
internal data class ServerNeighbors(val above: String?, val below: String?)

/**
 * Ids only: no resources are read here, so a row that never opens its menu pays nothing for it.
 * Titles are resolved while the menu is on screen.
 */
internal fun serverMenuActionIds(
    server: ProxyServerSummary,
    context: ServerRowContext,
    serverIndex: Int,
    totalServers: Int,
    neighbors: ServerNeighbors? = null,
): List<String> {
    val listOrder = context.sortMode == ProxyHomeSortMode.Default && context.searchQuery.isBlank()
    // In sections a row's neighbours are not the next servers of the list, so an arrow drops it on its neighbour.
    val canMove = if (context.sectionsShown) {
        listOrder && neighbors != null && context.canUse(ProxyHomeActionId.ReorderServer)
    } else {
        listOrder && context.canUse(ProxyHomeActionId.MoveServer)
    }
    val canMoveUp = canMove && if (context.sectionsShown) neighbors?.above != null else serverIndex > 0
    val canMoveDown = canMove &&
        if (context.sectionsShown) neighbors?.below != null else serverIndex in 0 until (totalServers - 1)
    return buildList {
        // Pinging this one server: offered while it is not being measured already.
        if (server.canTest && !server.latencyTesting && context.canUse(ProxyHomeActionId.TestServer)) add("ping")
        if (context.canUse(ProxyHomeActionId.CopyServer)) {
            // The QR code has its own "show-qr" entry; offering it here too listed it twice.
            (server.availableCopyFormats.intersect(context.availableCopyFormats) - ProxyHomeCopyFormat.QrCode)
                .forEach { format -> add("copy:" + format.name) }
        }
        if (
            context.canUse(ProxyHomeActionId.ShowServerQr) &&
            ProxyHomeCopyFormat.QrCode in server.availableCopyFormats &&
            ProxyHomeCopyFormat.QrCode in context.availableCopyFormats
        ) {
            add("show-qr")
        }
        if (context.canUse(ProxyHomeActionId.EditServer)) add("edit")
        if (context.canUse(ProxyHomeActionId.DeleteServer)) add("delete")
        if (context.canUse(ProxyHomeActionId.PinServer)) add(if (server.pinned) "unpin" else "pin")
        if (context.sectionsEditable && context.canUse(ProxyHomeActionId.EditSections)) add("move-to-section")
        if (
            context.canUse(ProxyHomeActionId.DeleteServer) || context.canUse(ProxyHomeActionId.TestVisibleServers) ||
            context.canUse(ProxyHomeActionId.PinServer)
        ) {
            add("select")
        }
        if (canMoveUp) add("move-up")
        if (canMoveDown) add("move-down")
    }
}

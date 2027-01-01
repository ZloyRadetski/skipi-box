// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.home.ProxyHomeServerMove
import app.skipi.app.home.resolveProxyHomeServerDrag
import app.skipi.app.home.resolveProxyHomeServerStep
import app.skipi.ui.resources.desktop_home_builtin_group_delete
import app.skipi.ui.resources.desktop_home_builtin_group_edit
import app.skipi.ui.resources.desktop_home_builtin_group_move
import app.skipi.ui.resources.desktop_home_bulk_refresh_not_connected
import app.skipi.ui.resources.desktop_home_clear_list_not_connected
import app.skipi.ui.resources.desktop_home_connection_test_unavailable
import app.skipi.ui.resources.desktop_home_delete_confirmation_not_connected
import app.skipi.ui.resources.desktop_home_format_unavailable
import app.skipi.ui.resources.desktop_home_group_move_out_of_range
import app.skipi.ui.resources.desktop_home_group_not_found
import app.skipi.ui.resources.desktop_home_invalid_server_id
import app.skipi.ui.resources.desktop_home_invalid_strategy_group_id
import app.skipi.ui.resources.desktop_home_invalid_strategy_member_id
import app.skipi.ui.resources.desktop_home_invalid_subscription_id
import app.skipi.ui.resources.desktop_home_manual_group_no_url
import app.skipi.ui.resources.desktop_home_no_delete_confirmation
import app.skipi.ui.resources.desktop_home_no_servers_for_tcp
import app.skipi.ui.resources.desktop_home_qr_import_unsupported
import app.skipi.ui.resources.desktop_home_qr_not_connected
import app.skipi.ui.resources.desktop_home_qr_unavailable
import app.skipi.ui.resources.desktop_home_reorder_default_sort_only
import app.skipi.ui.resources.desktop_home_restart_not_connected
import app.skipi.ui.resources.desktop_home_server_data_copied
import app.skipi.ui.resources.desktop_home_server_group_not_found
import app.skipi.ui.resources.desktop_home_server_move_not_visible
import app.skipi.ui.resources.desktop_home_server_move_out_of_range
import app.skipi.ui.resources.desktop_home_server_move_same
import app.skipi.ui.resources.desktop_home_server_not_found
import app.skipi.ui.resources.desktop_home_server_params_invalid
import app.skipi.ui.resources.desktop_home_strategy_member_not_found
import app.skipi.ui.resources.desktop_home_subscription_group_not_found
import app.skipi.ui.resources.desktop_home_subscription_not_found
import app.skipi.ui.resources.desktop_home_tcp_cancel_unavailable
import app.skipi.ui.resources.desktop_home_wait_subscription_check
import app.skipi.ui.resources.desktop_home_wait_subscription_update
import app.skipi.ui.resources.desktop_strategy_group_not_found
import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyHomeEffect
import app.skipi.app.home.ProxyHomeImportSource
import app.skipi.app.home.ProxyHomeQrPayload
import app.skipi.app.home.ProxyHomeServerKind
import app.skipi.app.home.ProxyHomeServerTool
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.ui.home.dialogs.SkipiAddSourceMode
import app.skipi.ui.resources.Res
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.UrlProxyServer
import features.proxy.server.model.encodePersistedProxyServer
import features.proxy.server.model.getUrlOrNull
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

internal class DesktopProxyHomeEffectContext(
    val decodedServers: List<Pair<DesktopStoredProxyServer, ProxyServer<*>?>> = emptyList(),
    val groupCatalog: DesktopProxyGroupCatalog = DesktopProxyGroups.create(
        DesktopServerLibrary(),
        DesktopSubscriptionLibrary(),
    ),
    val subscriptions: List<DesktopStoredSubscription> = emptyList(),
    val currentGroupServerIds: Set<Int> = emptySet(),
    val orderedVisibleServerIds: List<Int> = emptyList(),
    val selectedServerId: Int? = null,
    val pingingSubscriptionIds: Set<Int> = emptySet(),
    val updatingSubscription: Boolean = false,
    val confirmDeletion: Boolean = false,
    val sortMode: ProxyHomeSortMode = ProxyHomeSortMode.Default,
    val onToggleTunnel: () -> Unit = {},
    val onSelectServer: (Int) -> Unit = {},
    val onDeleteServer: (Int) -> Unit = {},
    val onMeasureServers: (List<Pair<Int, ProxyServer<*>>>) -> Unit = {},
    val onTestVisibleServers: ((List<String>) -> Result<Unit>)? = null,
    val onTestGroup: ((String) -> Result<Unit>)? = null,
    val onPingSubscription: (Int, List<Pair<Int, ProxyServer<*>>>) -> Unit = { _, targets -> onMeasureServers(targets) },
    val onUpdateSubscriptionById: (Int) -> Unit = {},
    val onRefreshAllSubscriptions: (() -> Unit)? = null,
    val onDeleteDuplicateServers: ((Set<Int>) -> Unit)? = null,
    val onDeleteInvalidServers: ((Set<Int>) -> Unit)? = null,
    val onRestartService: (() -> Unit)? = null,
    val onResetTunnel: (() -> Unit)? = null,
    val onDeleteAllServers: ((Set<Int>) -> Unit)? = null,
    val onDeleteServers: ((Set<Int>) -> Unit)? = null,
    val onSetServersPinned: ((Set<Int>, Boolean) -> Unit)? = null,
    val pinnedServerIds: Set<Int> = emptySet(),
    /** Keeps the user's section changes for a subscription, by its id. */
    val onSetSectionEdits: ((Int, features.subscription.SubscriptionSectionEdits) -> Unit)? = null,
    val onTestServer: ((String) -> Result<Unit>)? = null,
    val onCancelLatencyTests: (() -> Unit)? = null,
    val onTestConnection: ((Int) -> Unit)? = null,
    val onConfirmToolDeletion: ((ProxyHomeServerTool) -> Unit)? = null,
    val onSetSubscriptionEnabled: (Int, Boolean) -> Result<Unit> = { _, _ -> Result.success(Unit) },
    val onCreateServerDraft: (ProxyHomeServerKind) -> Unit = {},
    val onOpenAdd: (SkipiAddSourceMode) -> Unit = {},
    val onOpenImportDialog: () -> Unit = {},
    val onImportFromClipboard: () -> Unit = {},
    val onImportFromFile: () -> Unit = {},
    val onEditServer: (Int) -> Unit = {},
    val onDeleteServerConfirm: (Int) -> Unit = {},
    val onEditSubscription: (DesktopStoredSubscription) -> Unit = {},
    val onSetSortMode: (ProxyHomeSortMode) -> Unit = {},
    val onSetLocalMessage: (String) -> Unit = {},
    val onOpenEditGroup: (String?) -> Unit = {},
    val onDeleteSubscriptionConfirm: (Int) -> Unit = {},
    val onDeleteSubscription: (Int) -> Unit = {},
    val onMoveGroup: (Int, Int) -> Result<Unit> = { _, _ -> Result.success(Unit) },
    val onMoveServer: (fromServerId: Int, toServerId: Int) -> Result<Unit> = { _, _ -> Result.success(Unit) },
    val onShowServerQr: ((ProxyHomeQrPayload) -> Result<Unit>)? = null,
    val onOpenStrategyMemberPicker: (Int) -> Unit = {},
    val onSelectStrategyMember: (Int, Int) -> Unit = { _, _ -> },
) {
    fun handle(effect: ProxyHomeEffect): Result<Unit> = when (effect) {
        ProxyHomeEffect.ToggleTunnel -> invoke(onToggleTunnel)
        is ProxyHomeEffect.SelectServer -> effect.serverId.toIntOrNull()?.let { id ->
            if (id == selectedServerId) Result.success(Unit) else invoke { onSelectServer(id) }
        } ?: unsupported(desktopText(Res.string.desktop_home_invalid_server_id))
        is ProxyHomeEffect.TestServer -> onTestServer?.invoke(effect.serverId)
            ?: testVisibleServers(listOf(effect.serverId))
        is ProxyHomeEffect.TestConnection -> effect.serverId.toIntOrNull()?.let { id ->
            onTestConnection?.let { test -> invoke { test(id) } }
                ?: unsupported(desktopText(Res.string.desktop_home_connection_test_unavailable))
        } ?: unsupported(desktopText(Res.string.desktop_home_invalid_server_id))
        is ProxyHomeEffect.TestVisibleServers -> testVisibleServers(effect.serverIds)
        is ProxyHomeEffect.TestGroup -> onTestGroup?.let { callback ->
            runCatching { callback(effect.groupId) }.getOrElse { Result.failure(it) }
        } ?: groupCatalog.group(effect.groupId)?.let { group ->
            testServers(group.serverIds.map(Int::toString))
        } ?: unsupported(desktopText(Res.string.desktop_home_server_group_not_found))
        is ProxyHomeEffect.PingSubscription -> effect.id.toIntOrNull()?.let { id ->
            if (id in pingingSubscriptionIds && onCancelLatencyTests != null) {
                // Its hourglass is the same button: a second press stops the ping, as on Android.
                invoke(onCancelLatencyTests)
            } else if (pingingSubscriptionIds.isNotEmpty()) {
                unsupported(desktopText(Res.string.desktop_home_wait_subscription_check))
            } else {
                val groupId = DesktopProxyGroupIds.subscription(id)
                groupCatalog.group(groupId)?.let { group -> pingSubscription(id, group.serverIds.map(Int::toString)) }
                    ?: unsupported(desktopText(Res.string.desktop_home_subscription_group_not_found))
            }
        } ?: unsupported(desktopText(Res.string.desktop_home_invalid_subscription_id))
        ProxyHomeEffect.CancelLatencyTests -> onCancelLatencyTests?.let(::invoke)
            ?: unsupported(desktopText(Res.string.desktop_home_tcp_cancel_unavailable))
        is ProxyHomeEffect.RefreshSubscription -> findSubscription(effect.id)?.let { subscription ->
            if (subscription.url.isBlank()) unsupported(desktopText(Res.string.desktop_home_manual_group_no_url))
            else if (updatingSubscription) unsupported(desktopText(Res.string.desktop_home_wait_subscription_update))
            else invoke { onUpdateSubscriptionById(subscription.id) }
        } ?: unsupported(desktopText(Res.string.desktop_home_subscription_not_found))
        ProxyHomeEffect.RefreshAllSubscriptions -> refreshAllSubscriptions()
        is ProxyHomeEffect.ToggleSubscriptionEnabled -> findSubscription(effect.id)?.let { subscription ->
            onSetSubscriptionEnabled(subscription.id, !subscription.enabled)
        } ?: unsupported(desktopText(Res.string.desktop_home_subscription_not_found))
        is ProxyHomeEffect.AddServer -> invoke { onCreateServerDraft(effect.kind) }
        ProxyHomeEffect.AddSubscription -> invoke { onOpenAdd(SkipiAddSourceMode.Subscription) }
        is ProxyHomeEffect.ImportServers -> when (effect.source) {
            ProxyHomeImportSource.ManualInput -> invoke(onOpenImportDialog)
            ProxyHomeImportSource.QrCode -> unsupported(desktopText(Res.string.desktop_home_qr_import_unsupported))
            ProxyHomeImportSource.Clipboard -> invoke(onImportFromClipboard)
            ProxyHomeImportSource.File -> invoke(onImportFromFile)
        }
        is ProxyHomeEffect.EditServer -> effect.id.toIntOrNull()?.let { id ->
            if (decodedServers.any { it.first.id == id && it.second != null }) invoke { onEditServer(id) }
            else unsupported(desktopText(Res.string.desktop_home_server_not_found))
        } ?: unsupported(desktopText(Res.string.desktop_home_invalid_server_id))
        is ProxyHomeEffect.DeleteServer -> effect.id.toIntOrNull()?.let { id ->
            if (decodedServers.any { it.first.id == id }) {
                invoke { if (confirmDeletion) onDeleteServerConfirm(id) else onDeleteServer(id) }
            } else unsupported(desktopText(Res.string.desktop_home_server_not_found))
        } ?: unsupported(desktopText(Res.string.desktop_home_invalid_server_id))
        is ProxyHomeEffect.DeleteServers -> onDeleteServers?.let { delete ->
            invoke { delete(effect.serverIds.mapNotNullTo(linkedSetOf()) { it.toIntOrNull() }) }
        } ?: unsupported(desktopText(Res.string.desktop_home_clear_list_not_connected))
        is ProxyHomeEffect.SetServersPinned -> invoke {
            onSetServersPinned?.invoke(effect.serverIds.mapNotNullTo(linkedSetOf()) { it.toIntOrNull() }, effect.pinned)
        }
        is ProxyHomeEffect.SetSectionEdits -> {
            val subscriptionId = effect.groupId.removePrefix("subscription:").takeIf { it != effect.groupId }?.toIntOrNull()
            val save = onSetSectionEdits
            if (subscriptionId == null || save == null) {
                unsupported(desktopText(Res.string.desktop_home_subscription_not_found))
            } else {
                invoke { save(subscriptionId, effect.edits) }
            }
        }
        is ProxyHomeEffect.ShowServerQr -> showServerQr(effect.id)
        is ProxyHomeEffect.CopyServer -> effect.id.toIntOrNull()?.let { id ->
            if (effect.format == ProxyHomeCopyFormat.QrCode) showServerQr(effect.id)
            else copyServer(id, effect.format)
        } ?: unsupported(desktopText(Res.string.desktop_home_invalid_server_id))
        is ProxyHomeEffect.EditSubscription -> findSubscription(effect.id)?.let { subscription ->
            invoke { onEditSubscription(subscription) }
        } ?: unsupported(desktopText(Res.string.desktop_home_subscription_not_found))
        is ProxyHomeEffect.EditGroup -> {
            val groupId = effect.groupId
            if (groupId == null) {
                invoke { onOpenEditGroup(null) }
            } else {
                val subscriptionId = groupId.removePrefix("subscription:").toIntOrNull()
                if (subscriptionId == null) {
                    unsupported(desktopText(Res.string.desktop_home_builtin_group_edit))
                } else if (subscriptions.none { it.id == subscriptionId }) {
                    unsupported(desktopText(Res.string.desktop_home_group_not_found))
                } else {
                    invoke { onOpenEditGroup(groupId) }
                }
            }
        }
        is ProxyHomeEffect.DeleteGroup -> {
            val subscriptionId = effect.groupId.removePrefix("subscription:").toIntOrNull()
            if (subscriptionId == null) {
                unsupported(desktopText(Res.string.desktop_home_builtin_group_delete))
            } else if (subscriptions.none { it.id == subscriptionId }) {
                unsupported(desktopText(Res.string.desktop_home_group_not_found))
            } else {
                invoke {
                    if (confirmDeletion) onDeleteSubscriptionConfirm(subscriptionId)
                    else onDeleteSubscription(subscriptionId)
                }
            }
        }
        is ProxyHomeEffect.MoveGroup -> {
            val subscriptionId = effect.groupId.removePrefix("subscription:").toIntOrNull()
            if (subscriptionId == null) {
                unsupported(desktopText(Res.string.desktop_home_builtin_group_move))
            } else {
                val index = subscriptions.indexOfFirst { it.id == subscriptionId }
                val targetIndex = index + effect.offset
                if (index == -1 || targetIndex !in subscriptions.indices || effect.offset == 0) {
                    unsupported(desktopText(Res.string.desktop_home_group_move_out_of_range))
                } else {
                    onMoveGroup(subscriptionId, effect.offset)
                }
            }
        }
        is ProxyHomeEffect.MoveServer -> effect.serverId.toIntOrNull()?.let { id ->
            performMove(resolveProxyHomeServerStep(sortMode, orderedVisibleServerIds, id, effect.offset, pinnedServerIds))
        } ?: unsupported(desktopText(Res.string.desktop_home_invalid_server_id))
        is ProxyHomeEffect.ReorderServer -> {
            val fromServerId = effect.fromServerId.toIntOrNull()
            val toServerId = effect.toServerId.toIntOrNull()
            if (fromServerId == null || toServerId == null) {
                // Reordering only makes sense in the stored order, which is the first thing the refusal names.
                if (sortMode != ProxyHomeSortMode.Default) {
                    performMove(ProxyHomeServerMove.NotDefaultSort)
                } else {
                    unsupported(desktopText(Res.string.desktop_home_invalid_server_id))
                }
            } else {
                performMove(resolveProxyHomeServerDrag(sortMode, orderedVisibleServerIds, fromServerId, toServerId, pinnedServerIds))
            }
        }
        is ProxyHomeEffect.OpenStrategyMemberPicker -> effect.serverId.toIntOrNull()?.let { id ->
            if (decodedServers.firstOrNull { it.first.id == id }?.second is StrategyGroup) invoke { onOpenStrategyMemberPicker(id) }
            else unsupported(desktopText(Res.string.desktop_strategy_group_not_found))
        } ?: unsupported(desktopText(Res.string.desktop_home_invalid_strategy_group_id))
        is ProxyHomeEffect.SelectStrategyMember -> {
            val id = effect.serverId.toIntOrNull()
            val memberId = effect.memberId.toIntOrNull()
            if (id == null || memberId == null) unsupported(desktopText(Res.string.desktop_home_invalid_strategy_member_id))
            else if (decodedServers.firstOrNull { it.first.id == id }?.second !is StrategyGroup) unsupported(desktopText(Res.string.desktop_strategy_group_not_found))
            else if (decodedServers.none { it.first.id == memberId } || memberId == id) unsupported(desktopText(Res.string.desktop_home_strategy_member_not_found))
            else invoke { onSelectStrategyMember(id, memberId) }
        }
        is ProxyHomeEffect.SetSort -> invoke { onSetSortMode(effect.mode) }
        is ProxyHomeEffect.RunServerTool -> runServerTool(effect.tool)
        is ProxyHomeEffect.OpenExternalLink -> openExternalLink(effect.url)
    }


    private fun performMove(move: ProxyHomeServerMove): Result<Unit> = when (move) {
        is ProxyHomeServerMove.Swap -> onMoveServer(move.fromId, move.toId)
        ProxyHomeServerMove.NotDefaultSort ->
            unsupported(desktopText(Res.string.desktop_home_reorder_default_sort_only))
        ProxyHomeServerMove.OutOfRange -> unsupported(desktopText(Res.string.desktop_home_server_move_out_of_range))
        ProxyHomeServerMove.SameServer -> unsupported(desktopText(Res.string.desktop_home_server_move_same))
        ProxyHomeServerMove.NotVisible -> unsupported(desktopText(Res.string.desktop_home_server_move_not_visible))
    }
    private fun testServers(serverIds: Iterable<String>): Result<Unit> {
        val targets = subscriptionTestTargets(serverIds)
        if (targets.isEmpty()) {
            onSetLocalMessage(desktopText(Res.string.desktop_home_no_servers_for_tcp))
            return Result.success(Unit)
        }
        return invoke { onMeasureServers(targets) }
    }

    private fun testVisibleServers(serverIds: List<String>): Result<Unit> = onTestVisibleServers?.let { callback ->
        runCatching { callback(serverIds) }.getOrElse { Result.failure(it) }
    } ?: testServers(serverIds)

    private fun pingSubscription(subscriptionId: Int, serverIds: Iterable<String>): Result<Unit> {
        val targets = subscriptionTestTargets(serverIds)
        if (targets.isEmpty()) {
            onSetLocalMessage(desktopText(Res.string.desktop_home_no_servers_for_tcp))
            return Result.success(Unit)
        }
        return invoke { onPingSubscription(subscriptionId, targets) }
    }

    private fun subscriptionTestTargets(serverIds: Iterable<String>): List<Pair<Int, ProxyServer<*>>> =
        serverIds.distinct().mapNotNull { id ->
            val serverId = id.toIntOrNull() ?: return@mapNotNull null
            val server = decodedServers.firstOrNull { it.first.id == serverId }?.second
            server?.takeIf { it.canBePingedOnDesktop() }?.let { serverId to it }
        }

    private fun copyServer(serverId: Int, format: ProxyHomeCopyFormat): Result<Unit> {
        val server = decodedServers.firstOrNull { it.first.id == serverId }?.second
            ?: return unsupported(desktopText(Res.string.desktop_home_server_not_found))
        val copyText = when (format) {
            ProxyHomeCopyFormat.Url -> server.getUrlOrNull()
            ProxyHomeCopyFormat.FullJson -> server.encodePersistedProxyServer()
            ProxyHomeCopyFormat.QrCode -> null
        } ?: return unsupported(desktopText(Res.string.desktop_home_format_unavailable))
        return runCatching {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(copyText), null)
            onSetLocalMessage(desktopText(Res.string.desktop_home_server_data_copied))
        }
    }

    private fun showServerQr(serverIdValue: String): Result<Unit> {
        val serverId = serverIdValue.toIntOrNull()
            ?: return unsupported(desktopText(Res.string.desktop_home_invalid_server_id))
        val server = decodedServers.firstOrNull { (stored, _) -> stored.id == serverId }?.second
            ?: return unsupported(desktopText(Res.string.desktop_home_server_not_found))
        if (server !is UrlProxyServer<*>) {
            return unsupported(desktopText(Res.string.desktop_home_qr_unavailable))
        }
        if (server.validateBasic().isNotEmpty()) {
            return unsupported(desktopText(Res.string.desktop_home_server_params_invalid))
        }
        val text = runCatching { server.getUrlOrNull() }.getOrNull()
            ?: return unsupported(desktopText(Res.string.desktop_home_qr_unavailable))
        val callback = onShowServerQr
            ?: return unsupported(desktopText(Res.string.desktop_home_qr_not_connected))
        return runCatching {
            callback(ProxyHomeQrPayload(title = server.getInfo().remarks, text = text))
        }.getOrElse { error -> Result.failure(error) }
    }

    private fun findSubscription(id: String): DesktopStoredSubscription? =
        id.toIntOrNull()?.let { subscriptionId -> subscriptions.firstOrNull { it.id == subscriptionId } }

    /** Completes a tool after the Home confirmation dialog has been accepted. */
    fun confirmToolDeletion(tool: ProxyHomeServerTool): Result<Unit> = when (tool) {
        ProxyHomeServerTool.DeleteDuplicateServers -> deleteCurrentGroup(onDeleteDuplicateServers)
        ProxyHomeServerTool.DeleteInvalidServers -> deleteCurrentGroup(onDeleteInvalidServers)
        ProxyHomeServerTool.DeleteAllServers -> deleteCurrentGroup(onDeleteAllServers)
        else -> unsupported(desktopText(Res.string.desktop_home_no_delete_confirmation))
    }

    private fun runServerTool(tool: ProxyHomeServerTool): Result<Unit> = when (tool) {
        ProxyHomeServerTool.RestartService -> onRestartService?.let(::invoke)
            ?: unsupported(desktopText(Res.string.desktop_home_restart_not_connected))
        ProxyHomeServerTool.ResetTunnel -> onResetTunnel?.let(::invoke)
            ?: unsupported(desktopText(Res.string.desktop_home_restart_not_connected))
        ProxyHomeServerTool.DeleteDuplicateServers,
        ProxyHomeServerTool.DeleteInvalidServers,
        ProxyHomeServerTool.DeleteAllServers -> if (confirmDeletion) {
            onConfirmToolDeletion?.let { callback -> invoke { callback(tool) } }
                ?: unsupported(desktopText(Res.string.desktop_home_delete_confirmation_not_connected))
        } else {
            when (tool) {
                ProxyHomeServerTool.DeleteDuplicateServers -> deleteCurrentGroup(onDeleteDuplicateServers)
                ProxyHomeServerTool.DeleteInvalidServers -> deleteCurrentGroup(onDeleteInvalidServers)
                ProxyHomeServerTool.DeleteAllServers -> deleteCurrentGroup(onDeleteAllServers)
                else -> error("Unreachable server tool: $tool")
            }
        }
    }

    private fun deleteCurrentGroup(callback: ((Set<Int>) -> Unit)?): Result<Unit> = callback?.let { action ->
        invoke { action(currentGroupServerIds) }
    } ?: unsupported(desktopText(Res.string.desktop_home_clear_list_not_connected))

    private fun refreshAllSubscriptions(): Result<Unit> {
        val callback = onRefreshAllSubscriptions
            ?: return Result.failure(
                UnsupportedOperationException(desktopText(Res.string.desktop_home_bulk_refresh_not_connected)),
            )
        return invoke(callback)
    }

    private fun invoke(action: () -> Unit): Result<Unit> = runCatching(action)

    private fun unsupported(message: String): Result<Unit> = Result.failure(IllegalStateException(message))
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import app.skipi.ui.resources.common_edit_short
import app.skipi.ui.components.SkipiContentIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.items
import app.skipi.ui.components.SkipiMenu
import app.skipi.ui.components.SkipiMenuItem
import app.skipi.ui.components.SkipiMenuSection
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.skipi.app.home.ProxyHomeAction
import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyHomeDisplayOptions
import app.skipi.app.home.ProxyServerSummary
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_delete
import app.skipi.ui.resources.common_edit
import app.skipi.ui.resources.home_latency_milliseconds
import app.skipi.ui.resources.home_move_down
import app.skipi.ui.resources.home_move_up
import app.skipi.ui.resources.home_server_move_to_section
import app.skipi.ui.resources.home_ping_server
import app.skipi.ui.resources.home_pin_server
import app.skipi.ui.resources.home_select_server
import app.skipi.ui.resources.home_unpin_server
import app.skipi.ui.resources.proxy_server_list_latency_failed
import app.skipi.ui.resources.home_server_testing_latency
import app.skipi.ui.resources.home_show_qr_code
import app.skipi.ui.text.themedFontWeight
import app.skipi.ui.server.display.ProtocolColorUtils
import app.skipi.ui.home.sections.LocalMoveServerToSection
import app.skipi.ui.theme.SkipiTheme
import app.skipi.ui.theme.StatusColorDefaults
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun serverMenuActionTitle(id: String): String = when {
    id.startsWith("copy:") -> copyFormatTitle(
        ProxyHomeCopyFormat.entries.first { it.name == id.substringAfter("copy:") },
    )
    id == "ping" -> stringResource(Res.string.home_ping_server)
    id == "show-qr" -> stringResource(Res.string.home_show_qr_code)
    id == "edit" -> stringResource(Res.string.common_edit)
    id == "delete" -> stringResource(Res.string.common_delete)
    id == "select" -> stringResource(Res.string.home_select_server)
    id == "pin" -> stringResource(Res.string.home_pin_server)
    id == "unpin" -> stringResource(Res.string.home_unpin_server)
    id == "move-up" -> stringResource(Res.string.home_move_up)
    id == "move-to-section" -> stringResource(Res.string.home_server_move_to_section)
    else -> stringResource(Res.string.home_move_down)
}

internal fun handleServerMenuAction(
    actionId: String,
    server: ProxyServerSummary,
    onAction: (ProxyHomeAction) -> Unit,
    onMoveToSection: ((ProxyServerSummary) -> Unit)? = null,
    neighbors: ServerNeighbors? = null,
) {
    when {
        neighbors != null && actionId == "move-up" ->
            neighbors.above?.let { onAction(ProxyHomeAction.ReorderServer(server.id, it)) }
        neighbors != null && actionId == "move-down" ->
            neighbors.below?.let { onAction(ProxyHomeAction.ReorderServer(server.id, it)) }
        actionId == "move-to-section" -> onMoveToSection?.invoke(server)
        actionId.startsWith("copy:") -> ProxyHomeCopyFormat.entries
            .firstOrNull { it.name == actionId.substringAfter("copy:") }
            ?.let { format -> onAction(ProxyHomeAction.CopyServer(server.id, format)) }
        actionId == "ping" -> onAction(ProxyHomeAction.TestServer(server.id))
        actionId == "show-qr" -> onAction(ProxyHomeAction.ShowServerQr(server.id))
        actionId == "edit" -> onAction(ProxyHomeAction.EditServer(server.id))
        actionId == "delete" -> onAction(ProxyHomeAction.DeleteServer(server.id))
        actionId == "select" -> onAction(ProxyHomeAction.ToggleServerMark(server.id))
        actionId == "pin" -> onAction(ProxyHomeAction.SetServersPinned(listOf(server.id), pinned = true))
        actionId == "unpin" -> onAction(ProxyHomeAction.SetServersPinned(listOf(server.id), pinned = false))
        actionId == "move-up" -> onAction(ProxyHomeAction.MoveServer(server.id, -1))
        actionId == "move-down" -> onAction(ProxyHomeAction.MoveServer(server.id, 1))
    }
}

/** The parts of a server row menu, top to bottom. */
internal data class ServerMenuLayout(val quick: List<String>, val rows: List<String>, val moves: List<String>)

/** Copies the server's link. */
internal val ShareServerActionId = "copy:" + ProxyHomeCopyFormat.Url.name

/** The frequent commands go side by side on top, "select" and "share" follow, "delete" ends the list, and the arrows stay at the very bottom. */
internal fun serverMenuLayout(actionIds: List<String>): ServerMenuLayout {
    val quick = listOf("ping", "edit", "pin", "unpin").filter { it in actionIds }
    val moves = actionIds.filter { it == "move-up" || it == "move-down" }
    val rows = (actionIds - quick.toSet() - moves.toSet())
        .sortedBy { id ->
            when (id) {
                "select" -> 0
                ShareServerActionId -> 1
                "delete" -> 3
                else -> 2
            }
        }
    return ServerMenuLayout(quick, rows, moves)
}

@Composable
private fun MenuDivider() {
    Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(SkipiTheme.colors.outline.copy(alpha = 0.2f)))
}

/**
 * The bottom of a menu that moves its item: "move-up" and "move-down" as arrows side by side. Arrows alone: two
 * labelled items never fit the menu's width.
 */
@Composable
internal fun MenuMoveArrows(moves: List<String>, title: @Composable (String) -> String, onClick: (String) -> Unit) {
    MenuDivider()
    Row(modifier = Modifier.fillMaxWidth()) {
        moves.forEach { actionId ->
            val label = title(actionId)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clickable { onClick(actionId) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (actionId == "move-up") "↑" else "↓",
                    color = SkipiTheme.colors.onSurface,
                    style = SkipiTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun ServerMenuQuickActions(actionIds: List<String>, onClick: (String) -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth()) {
            actionIds.forEach { actionId ->
                Column(
                    modifier = Modifier.weight(1f).clickable { onClick(actionId) }.padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SkipiContentIcon(
                        imageVector = serverMenuActionIcon(actionId),
                        contentDescription = null,
                        fallbackTint = SkipiTheme.colors.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        // A third of the menu does not fit "Edit" in every language.
                        text = if (actionId == "edit") stringResource(Res.string.common_edit_short) else serverMenuActionTitle(actionId),
                        color = SkipiTheme.colors.onSurface,
                        style = SkipiTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        MenuDivider()
    }
}

@Composable
internal fun ServerListItem(
    server: ProxyServerSummary,
    context: ServerRowContext,
    serverIndex: Int,
    totalServers: Int,
    onAction: (ProxyHomeAction) -> Unit,
    inSubscriptionGroup: Boolean = false,
    isDragging: Boolean = false,
    dragModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    neighbors: ServerNeighbors? = null,
) {
    val moveToSection = LocalMoveServerToSection.current
    val serverLatencyMs = server.latencyMs
    val latencyText = when {
        server.latencyTesting -> stringResource(Res.string.home_server_testing_latency)
        serverLatencyMs != null -> stringResource(Res.string.home_latency_milliseconds, serverLatencyMs)
        server.latencyError -> server.latencyErrorText?.takeIf(String::isNotBlank)
            ?: stringResource(Res.string.proxy_server_list_latency_failed)
        else -> null
    }
    val latencyColor = serverLatencyColor(server, context.displayOptions)
    // User-chosen protocol colors win; otherwise the theme-aware defaults (readable in light and dark).
    val protocolColor = ProtocolColorUtils.resolveProtocolColor(
        protocol = server.protocol,
        isDark = SkipiTheme.colors.isDark,
        customColors = context.displayOptions.protocolColors,
    )

    run {
        var menuExpanded by remember(server.id) { mutableStateOf(false) }
        // The menu (rows, strings, animation state) is built only once the row was long-pressed, and then stays so its
        // closing animation can play; a row that is never opened pays nothing for it.
        var menuComposed by remember(server.id) { mutableStateOf(false) }
        SkipiProxyServerCompactListCard(
            state = SkipiProxyServerCompactListCardState(
                flag = server.flag,
                title = server.title,
                summary = server.address,
                protocol = server.protocol,
                protocolColor = protocolColor,
                transport = server.transport,
                transportTextColor = Color.White.copy(alpha = 0.9f),
                transportContainerColor = Color(0xFF40505A).copy(alpha = 0.5f),
                selected = server.selected,
                marked = if (context.selecting) server.id in context.markedServerIds else null,
                inSubscriptionGroup = inSubscriptionGroup,
                latencyText = latencyText,
                latencyTesting = server.latencyTesting,
                latencyColor = latencyColor,
                progressColor = SkipiTheme.colors.accent,
                isStrategyGroup = server.isStrategyGroup,
                isDragging = isDragging,
                pinned = server.pinned,
                menuOpen = menuExpanded,
            ),
            colors = SkipiProxyServerCompactListCardColors(
                surface = SkipiTheme.colors.surface,
                selectedSurface = SkipiTheme.colors.surfaceVariant,
            ),
            titleFontWeight = themedFontWeight(FontWeight.SemiBold),
            latencyFontWeight = themedFontWeight(FontWeight.Medium),
            // While servers are being picked, both gestures pick: no row menu, no change of the active server.
            onSelect = {
                onAction(
                    if (context.selecting) ProxyHomeAction.ToggleServerMark(server.id)
                    else ProxyHomeAction.SelectServer(server.id),
                )
            },
            onLongPress = {
                if (context.selecting) {
                    onAction(ProxyHomeAction.ToggleServerMark(server.id))
                } else {
                    menuComposed = true
                    menuExpanded = true
                }
            },
            overlay = {
                val menuActions = if (menuComposed) serverMenuActionIds(server, context, serverIndex, totalServers, neighbors) else emptyList()
                if (menuActions.isNotEmpty()) {
                    val layout = serverMenuLayout(menuActions)
                    val moves = layout.moves
                    val commandItems = layout.rows.map { actionId ->
                        SkipiMenuItem(
                            title = serverMenuActionTitle(actionId),
                            icon = serverMenuActionIcon(actionId),
                            key = actionId,
                            destructive = actionId == "delete",
                            onClick = { handleServerMenuAction(actionId, server, onAction, moveToSection, neighbors) },
                        )
                    }
                    SkipiMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        sections = listOf(SkipiMenuSection(commandItems)),
                        closeOnSelection = true,
                        header = if (layout.quick.isEmpty()) null else {
                            {
                                ServerMenuQuickActions(layout.quick) { actionId ->
                                    menuExpanded = false
                                    handleServerMenuAction(actionId, server, onAction, moveToSection, neighbors)
                                }
                            }
                        },
                        // Up and down sit side by side. Arrows alone: two labelled items never fit the menu's width.
                        footer = if (moves.isEmpty()) null else {
                            {
                                MenuMoveArrows(moves, title = { serverMenuActionTitle(it) }) { actionId ->
                                    menuExpanded = false
                                    handleServerMenuAction(actionId, server, onAction, moveToSection, neighbors)
                                }
                            }
                        },
                    )
                }
            },
            modifier = modifier,
            dragModifier = dragModifier,
        )
    }
}

@Composable
internal fun serverLatencyColor(
    server: ProxyServerSummary,
    options: ProxyHomeDisplayOptions,
): Color {
    if (server.latencyTesting) return SkipiTheme.colors.accent

    val latencyMs = server.latencyMs
    if (latencyMs == null && !server.latencyError) return SkipiTheme.colors.onSurfaceVariant

    val darkTheme = SkipiTheme.colorScheme.isDark
    val failedColor = options.latencyErrorColor?.let { Color(it) } ?: StatusColorDefaults.statusStopped(darkTheme)
    return when {
        server.latencyError || latencyMs == null || latencyMs >= 400L -> failedColor
        latencyMs < 100L -> options.latencyFastColor?.let { Color(it) } ?: StatusColorDefaults.pingFast(darkTheme)
        latencyMs < 200L -> options.latencyMediumColor?.let { Color(it) } ?: StatusColorDefaults.pingMedium(darkTheme)
        else -> options.latencySlowColor?.let { Color(it) } ?: StatusColorDefaults.pingSlow(darkTheme)
    }
}

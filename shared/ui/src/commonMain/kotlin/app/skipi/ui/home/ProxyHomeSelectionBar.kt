// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import app.skipi.ui.components.SkipiIcon
import app.skipi.ui.components.SkipiMenuIcons
import app.skipi.ui.resources.home_select_all_short
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.skipi.app.home.ProxyHomeAction
import app.skipi.app.home.ProxyHomeActionId
import app.skipi.app.home.ProxyHomeUiState
import app.skipi.ui.components.DeleteConfirmationDialog
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_cancel
import app.skipi.ui.resources.common_delete
import app.skipi.ui.resources.home_delete_selected_title
import app.skipi.ui.resources.home_pin_server
import app.skipi.ui.resources.home_ping_server
import app.skipi.ui.resources.home_selected_count
import app.skipi.ui.resources.home_unpin_server
import app.skipi.ui.theme.SkipiTheme
import org.jetbrains.compose.resources.stringResource

/** The joint actions on the picked servers, shown while selection mode is on. */
@Composable
internal fun HomeServerSelectionBar(
    state: ProxyHomeUiState,
    onAction: (ProxyHomeAction) -> Unit,
) {
    val marked = state.markedServerIds.toList()
    var confirmDelete by remember { mutableStateOf(false) }
    // The button unpins only when everything picked is pinned already; otherwise it pins the rest.
    val allPinned = state.pages.asSequence().flatMap { it.servers }
        .filter { it.id in state.markedServerIds }
        .all { it.pinned }

    SelectionBar(
        count = marked.size,
        allPinned = allPinned,
        canPing = canUseHomeAction(state, ProxyHomeActionId.TestVisibleServers) && !state.isTestingLatency,
        canPin = canUseHomeAction(state, ProxyHomeActionId.PinServer),
        canDelete = canUseHomeAction(state, ProxyHomeActionId.DeleteServer),
        onCancel = { onAction(ProxyHomeAction.ClearServerMarks) },
        onSelectAll = { onAction(ProxyHomeAction.MarkAllServers) },
        onPing = { onAction(ProxyHomeAction.TestVisibleServers(marked)) },
        onPin = { onAction(ProxyHomeAction.SetServersPinned(marked, pinned = !allPinned)) },
        onDelete = { confirmDelete = true },
    )

    DeleteConfirmationDialog(
        show = confirmDelete,
        title = stringResource(Res.string.home_delete_selected_title, marked.size),
        onDismissRequest = { confirmDelete = false },
        onConfirm = {
            confirmDelete = false
            onAction(ProxyHomeAction.DeleteServers(marked))
        },
    )
}

/** The bar itself: cancel, the count and "all" on top, the joint actions side by side under them. */
@Composable
internal fun SelectionBar(
    count: Int,
    allPinned: Boolean,
    canPing: Boolean,
    canPin: Boolean,
    canDelete: Boolean,
    onCancel: () -> Unit,
    onSelectAll: () -> Unit,
    onPing: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit,
) {
    // Its own card: bare text over a photo or a seasonal background is unreadable.
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        colors = CardDefaults.defaultColors(
            color = SkipiTheme.colors.surface,
            contentColor = SkipiTheme.colors.onSurface,
        ),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) {
                SkipiIcon(
                    imageVector = MiuixIcons.Close,
                    contentDescription = stringResource(Res.string.common_cancel),
                    fallbackTint = SkipiTheme.colors.onSurface,
                )
            }
            Text(
                text = stringResource(Res.string.home_selected_count, count),
                color = SkipiTheme.colors.onSurface,
                style = SkipiTheme.typography.titleSmall,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            Row(
                modifier = Modifier.clickable(onClick = onSelectAll).heightIn(min = 40.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SkipiIcon(
                    imageVector = SkipiMenuIcons.Select,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    fallbackTint = SkipiTheme.colors.onSurface,
                )
                Text(
                    text = stringResource(Res.string.home_select_all_short),
                    color = SkipiTheme.colors.onSurface,
                    style = SkipiTheme.typography.labelLarge,
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            SelectionAction(SkipiMenuIcons.Ping, stringResource(Res.string.home_ping_server), canPing, onPing)
            SelectionAction(
                if (allPinned) SkipiMenuIcons.Unpin else SkipiMenuIcons.Pin,
                stringResource(if (allPinned) Res.string.home_unpin_server else Res.string.home_pin_server),
                canPin,
                onPin,
            )
            SelectionAction(
                SkipiMenuIcons.Delete,
                stringResource(Res.string.common_delete),
                canDelete,
                onDelete,
                color = SkipiTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun RowScope.SelectionAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    color: Color = SkipiTheme.colors.onSurface,
) {
    val shown = if (enabled) color else color.copy(alpha = 0.38f)
    Column(
        modifier = Modifier.weight(1f).clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SkipiIcon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = shown)
        Text(
            text = label,
            color = shown,
            style = SkipiTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

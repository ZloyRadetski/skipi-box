// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.config

import app.skipi.ui.resources.configs_import_clipboard
import app.skipi.ui.resources.configs_import_file
import app.skipi.ui.resources.configs_add_new
import app.skipi.ui.components.SkipiMenuItem
import app.skipi.ui.components.SkipiMenuIcons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.skipi.ui.components.AppEntriesMenu
import app.skipi.ui.components.AppWindowDialog
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_cancel
import app.skipi.ui.resources.common_delete
import app.skipi.ui.resources.common_edit
import app.skipi.ui.resources.configs_duplicate
import app.skipi.ui.resources.configs_export
import app.skipi.ui.resources.configs_export_base64
import app.skipi.ui.resources.configs_export_menu
import app.skipi.ui.resources.configs_import_url
import app.skipi.ui.resources.configs_import_url_dialog_summary
import app.skipi.ui.resources.configs_import_url_dialog_title
import app.skipi.ui.resources.configs_raw_edit
import app.skipi.ui.resources.configs_source_url
import app.skipi.ui.resources.configs_ui_edit
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Exact shared presentation for importing a config by URL. Clipboard and fetching stay with the caller. */
@Composable
fun SkipiTrafficConfigUrlImportDialog(
    show: Boolean,
    url: String,
    onUrlChange: (String) -> Unit,
    onDismissRequest: () -> Unit,
    onImport: (String) -> Unit,
) {
    if (!show) return
    AppWindowDialog(
        show = true,
        title = stringResource(Res.string.configs_import_url_dialog_title),
        onDismissRequest = onDismissRequest,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(Res.string.configs_import_url_dialog_summary),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            TextField(
                state = rememberTextFieldState(initialText = url),
                inputTransformation = { onUrlChange(asCharSequence().toString()) },
                label = stringResource(Res.string.configs_source_url),
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.padding(bottom = 16.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(text = stringResource(Res.string.common_cancel), onClick = onDismissRequest)
                Spacer(Modifier.width(12.dp))
                TextButton(
                    text = stringResource(Res.string.configs_import_url),
                    enabled = url.isNotBlank(),
                    onClick = { onImport(url.trim()) },
                )
            }
        }
    }
}

/**
 * Shared profile action menu: editing (visual first, then raw), duplicating and an export submenu. Enabling,
 * refreshing and deleting live on the profile card. Actions are injected so storage, navigation, and import
 * policy stay platform-owned.
 */
@Composable
fun SkipiTrafficConfigContextMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    onRawEdit: () -> Unit,
    onUiEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onExport: () -> Unit,
    onExportBase64: () -> Unit,
) {
    AppEntriesMenu(
        show = show,
        items = listOf(
            SkipiMenuItem(title = stringResource(Res.string.configs_ui_edit), icon = SkipiMenuIcons.Edit, onClick = onUiEdit),
            SkipiMenuItem(title = stringResource(Res.string.configs_raw_edit), icon = SkipiMenuIcons.Code, onClick = onRawEdit),
            SkipiMenuItem(title = stringResource(Res.string.configs_duplicate), icon = SkipiMenuIcons.Duplicate, onClick = onDuplicate),
            SkipiMenuItem(
                title = stringResource(Res.string.configs_export_menu),
                icon = SkipiMenuIcons.Export,
                children = listOf(
                    SkipiMenuItem(title = stringResource(Res.string.configs_export), icon = SkipiMenuIcons.File, onClick = onExport),
                    SkipiMenuItem(title = stringResource(Res.string.configs_export_base64), icon = SkipiMenuIcons.Code, onClick = onExportBase64),
                ),
            ),
        ),
        onDismissRequest = onDismissRequest,
    )
}

@Composable
fun SkipiTrafficConfigProxyGroupContextMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    AppEntriesMenu(
        show = show,
        items = listOf(
            SkipiMenuItem(title = stringResource(Res.string.common_edit), icon = SkipiMenuIcons.Edit, onClick = onEdit),
            SkipiMenuItem(title = stringResource(Res.string.configs_duplicate), icon = SkipiMenuIcons.Duplicate, onClick = onDuplicate),
            SkipiMenuItem(title = stringResource(Res.string.common_delete), icon = SkipiMenuIcons.Delete, onClick = onDelete),
        ),
        onDismissRequest = onDismissRequest,
    )
}

/** The menu of the "add configuration" button. [onImportFile] is offered by hosts that can open a file. */
@Composable
fun SkipiTrafficConfigAddMenu(
    show: Boolean,
    onDismissRequest: () -> Unit,
    onCreate: () -> Unit,
    onImportClipboard: () -> Unit,
    onImportUrl: () -> Unit,
    onImportFile: (() -> Unit)? = null,
) {
    val create = stringResource(Res.string.configs_add_new)
    val file = stringResource(Res.string.configs_import_file)
    val clipboard = stringResource(Res.string.configs_import_clipboard)
    val url = stringResource(Res.string.configs_import_url)
    AppEntriesMenu(
        show = show,
        items = buildList {
            add(SkipiMenuItem(title = create, icon = SkipiMenuIcons.Add, onClick = onCreate))
            if (onImportFile != null) add(SkipiMenuItem(title = file, icon = SkipiMenuIcons.File, onClick = onImportFile))
            add(SkipiMenuItem(title = clipboard, icon = SkipiMenuIcons.Paste, onClick = onImportClipboard))
            add(SkipiMenuItem(title = url, icon = SkipiMenuIcons.Download, onClick = onImportUrl))
        },
        onDismissRequest = onDismissRequest,
    )
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.config

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import app.skipi.ui.components.ImportModeDialog
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_merge_import
import app.skipi.ui.resources.common_replace_existing
import app.skipi.ui.resources.routing_import_clipboard_message
import app.skipi.ui.resources.routing_import_clipboard_title
import app.skipi.ui.resources.routing_table_import_counts
import app.skipi.ui.resources.routing_table_import_final
import app.skipi.ui.resources.routing_table_import_skipped
import app.skipi.ui.resources.routing_table_skip_dns
import app.skipi.ui.resources.routing_table_skip_inbound
import app.skipi.ui.resources.routing_table_skip_outbound
import app.skipi.ui.text.formatTemplate
import features.clipboard.ClipboardImportMode
import features.config.V2rayRoutingImport
import features.config.V2rayRoutingSkipReason
import org.jetbrains.compose.resources.stringResource

/** Asks how to bring in the rules of a v2rayN export: [onMode] merges them with the rules here or replaces those. */
@Composable
fun SkipiRoutingImportDialog(
    import: V2rayRoutingImport?,
    onDismissRequest: () -> Unit,
    onMode: (V2rayRoutingImport, ClipboardImportMode) -> Unit,
) {
    val skippedNames = import?.skipped.orEmpty().take(3).map { skipped ->
        when (skipped.reason) {
            V2rayRoutingSkipReason.DnsOnly -> stringResource(Res.string.routing_table_skip_dns).formatTemplate("name" to skipped.name.ifBlank { "?" })
            V2rayRoutingSkipReason.UnknownOutbound -> stringResource(Res.string.routing_table_skip_outbound).formatTemplate("name" to skipped.name.ifBlank { "?" }, "tag" to skipped.detail)
            V2rayRoutingSkipReason.InboundTag -> stringResource(Res.string.routing_table_skip_inbound).formatTemplate("name" to skipped.name.ifBlank { "?" })
        }
    }
    val message = buildString {
        if (import != null) {
            append(stringResource(Res.string.routing_import_clipboard_message).formatTemplate("count" to import.rows.size))
            append('\n')
            append(stringResource(Res.string.routing_table_import_counts).formatTemplate("on" to import.rows.count { it.enabled }, "off" to import.rows.count { !it.enabled }))
            import.finalPolicy?.let { append('\n').append(stringResource(Res.string.routing_table_import_final).formatTemplate("policy" to routeLabel(it))) }
            if (import.skipped.isNotEmpty()) {
                val more = import.skipped.size - skippedNames.size
                append('\n').append(stringResource(Res.string.routing_table_import_skipped).formatTemplate("names" to skippedNames.joinToString("; ") + if (more > 0) " +$more" else ""))
            }
        }
    }
    ImportModeDialog(
        show = import != null,
        title = stringResource(Res.string.routing_import_clipboard_title),
        message = message,
        mergeText = stringResource(Res.string.common_merge_import),
        replaceText = stringResource(Res.string.common_replace_existing),
        onDismissRequest = onDismissRequest,
        onModeSelected = { mode -> import?.let { onMode(it, mode) } },
    )
}

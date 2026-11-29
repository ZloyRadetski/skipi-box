// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.config

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import app.skipi.ui.home.SkipiHorizontalPaneDivider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.app.config.TrafficConfigEditorController
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.configs_rules_add
import app.skipi.ui.resources.color_picker_apply
import app.skipi.ui.resources.routing_table_col_name
import app.skipi.ui.resources.routing_table_col_network
import app.skipi.ui.resources.routing_table_col_port
import app.skipi.ui.resources.routing_table_col_protocol
import app.skipi.ui.resources.routing_table_col_route
import app.skipi.ui.resources.routing_table_col_targets
import app.skipi.ui.resources.routing_table_complex_label
import app.skipi.ui.resources.routing_table_empty
import app.skipi.ui.resources.routing_table_final
import app.skipi.ui.resources.routing_table_final_hint
import app.skipi.ui.resources.routing_table_import_clipboard
import app.skipi.ui.resources.routing_table_import_file
import app.skipi.ui.resources.routing_table_import_url
import app.skipi.ui.resources.routing_table_search
import app.skipi.ui.resources.routing_table_toggle
import app.skipi.ui.resources.routing_table_unwritable
import app.skipi.ui.resources.routing_unnamed_rule
import app.skipi.ui.server.display.ProtocolColorUtils
import app.skipi.ui.text.formatTemplate
import app.skipi.ui.theme.SkipiTheme
import app.skipi.ui.theme.StatusColorDefaults
import features.config.RoutingTable
import features.config.RoutingTableEntry
import features.config.ShadowrocketRule
import features.config.applicationStatus
import features.config.TrafficConfigState
import features.config.toRoutingTable
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Where a v2rayN rule export comes from; the host reads it, since files, clipboard and links are platform work. */
enum class RoutingImportSource { File, Clipboard, Url }

private const val RoutingTableDesignWidth = 900f
private const val RoutingTableMaxZoom = 1.5f

/**
 * The rules of a profile as one table with the editor of the open rule beneath it. Edits are written to the profile
 * through [controller] shortly after they are made. The host supplies the server picker, the editor of rules that do
 * not fit the table, and the reading of imports.
 */
@Composable
fun SkipiTrafficConfigRoutingTable(
    profile: TrafficConfigState,
    controller: TrafficConfigEditorController,
    state: SkipiRoutingTableState,
    contentPadding: PaddingValues,
    onPickPolicy: (current: String) -> Unit,
    onEditRule: (ShadowrocketRule) -> Unit,
    onImport: (RoutingImportSource) -> Unit,
    modifier: Modifier = Modifier,
    notice: String? = null,
    canApply: Boolean = false,
    onApply: (() -> Unit)? = null,
    /** What the last configuration build did not apply; a rule it concerns shows a badge. */
    unappliedRules: List<String> = emptyList(),
) {
    val table = remember(profile.rawConfig) { profile.rawConfig.toRoutingTable() }
    val currentController by rememberUpdatedState(controller)

    LaunchedEffect(state.version) {
        if (state.hasPendingEdit()) {
            delay(state.delayMillis())
            state.flush(profile.id, currentController)
        }
    }
    DisposableEffect(state, profile.id) {
        state.attachFlusher { state.flush(profile.id, currentController) }
        onDispose {
            state.flush(profile.id, currentController)
            state.attachFlusher(null)
        }
    }
    LaunchedEffect(table) { state.reconcile(table) }

    val query = state.query.trim().lowercase()
    val visible = remember(table, query) {
        if (query.isEmpty()) table.entries else table.entries.filter { it.matches(query) }
    }

    // The table is laid out for about 900 dp and zoomed to the width it is given, so on a big screen it fills the
    // window instead of sitting small in a corner. Wider than the cap, the flexible columns take the extra room.
    BoxWithConstraints(modifier.fillMaxSize().padding(contentPadding)) {
        val density = LocalDensity.current
        val zoom = (maxWidth.value / RoutingTableDesignWidth).coerceIn(1f, RoutingTableMaxZoom)
        // The editor takes at most half of the height (in the zoomed dp), so a low window still shows several rules.
        val editorHeight = (maxHeight.value / zoom * 0.53f).coerceIn(260f, 352f).dp
        // Dragging the handle above the editor changes its height; the list keeps at least a fifth of the window.
        val editorMaxHeight = maxOf(editorHeight, (maxHeight.value / zoom * 0.8f).dp)
        val editorExtra = remember { mutableStateOf(0.dp) }
        CompositionLocalProvider(LocalDensity provides Density(density.density * zoom, density.fontScale)) {
    Column(Modifier.fillMaxSize()) {
        RoutingTableToolbar(
            state = state,
            canApply = canApply || state.hasPendingEdit(),
            onApply = onApply,
            onAdd = state::startNew,
            onImport = onImport,
        )
        val message = notice ?: state.unwritable.takeIf { it.isNotEmpty() }?.let {
            stringResource(Res.string.routing_table_unwritable).formatTemplate("values" to it.joinToString(", "))
        }
        if (message != null) {
            Text(message, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
        }
        RoutingTableHeader()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (table.entries.isEmpty() && table.finalRule == null) {
                Text(stringResource(Res.string.routing_table_empty), color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(12.dp))
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(visible, key = RoutingTableEntry::lineNumber) { entry ->
                    RoutingTableRowView(entry, selected = state.selectedLine == entry.lineNumber && !state.isNew, state = state, profileId = profile.id, controller = controller, unappliedRules = unappliedRules)
                }
            }
        }
        RoutingTableFinalRow(table, selected = state.isFinalSelected, onClick = { state.selectFinal(table.finalRule) })
        if (state.hasEditor) {
            // Read only while measuring, so a drag relayouts the editor and never recomposes the table.
            SkipiHorizontalPaneDivider(
                onDrag = { delta ->
                    editorExtra.value = (editorExtra.value - delta)
                        .coerceIn(EditorMinHeight - editorHeight, editorMaxHeight - editorHeight)
                },
                height = 8.dp,
            )
            RoutingTableEditor(
                profile, table, state, controller,
                height = { (editorHeight + editorExtra.value).coerceIn(EditorMinHeight, editorMaxHeight) },
                onPickPolicy, onEditRule,
            )
        }
    }
        }
    }
}

private val EditorMinHeight = 160.dp

private fun RoutingTableEntry.matches(query: String): Boolean {
    val row = row
    val haystack = if (row == null) {
        rule.listSummaryText()
    } else {
        (listOf(row.name) + row.domains + row.ips + row.processes).joinToString("\n")
    }
    return haystack.lowercase().contains(query) || rule.remarks.lowercase().contains(query)
}

private fun ShadowrocketRule.listSummaryText(): String = "$type $value"

private val CheckColumn = 36.dp
private val NameColumn = 190.dp
private val RouteColumn = 84.dp
private val PortColumn = 96.dp
private val ProtocolColumn = 110.dp
private val NetworkColumn = 56.dp
private val RowLabelWidth = 86.dp

@Composable
private fun RoutingTableToolbar(
    state: SkipiRoutingTableState,
    canApply: Boolean,
    onApply: (() -> Unit)?,
    onAdd: () -> Unit,
    onImport: (RoutingImportSource) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ToolbarButton(stringResource(Res.string.configs_rules_add), onClick = onAdd)
        ToolbarButton(stringResource(Res.string.routing_table_import_file)) { onImport(RoutingImportSource.File) }
        ToolbarButton(stringResource(Res.string.routing_table_import_clipboard)) { onImport(RoutingImportSource.Clipboard) }
        ToolbarButton(stringResource(Res.string.routing_table_import_url)) { onImport(RoutingImportSource.Url) }
        Spacer(Modifier.weight(1f))
        if (onApply != null) {
            ToolbarButton(
                text = stringResource(Res.string.color_picker_apply),
                primary = canApply,
                enabled = canApply,
                modifier = Modifier.testTag("routing-apply"),
                onClick = onApply,
            )
            Spacer(Modifier.width(8.dp))
        }
        RoutingTableSearch(state)
    }
}

@Composable
private fun RoutingTableSearch(state: SkipiRoutingTableState) {
    Box(Modifier.width(240.dp)) {
        CompactField(
            initial = state.query,
            key = Unit,
            tag = "routing-search",
            placeholder = stringResource(Res.string.routing_table_search),
        ) { value -> state.query = value }
    }
}

/** A one-line field as low as the buttons: its label sits above it, unlike the standard field's floating label. */
@Composable
internal fun CompactField(
    initial: String,
    key: Any,
    tag: String,
    placeholder: String? = null,
    onValue: (String) -> Unit,
) {
    val text = remember(key) { TextFieldState(initial) }
    Box(
        Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(8.dp)).background(SkipiTheme.colors.surfaceVariant).padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (placeholder != null && text.text.isEmpty()) {
            Text(placeholder, fontSize = 12.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            state = text,
            lineLimits = TextFieldLineLimits.SingleLine,
            inputTransformation = InputTransformation { onValue(asCharSequence().toString()) },
            textStyle = MiuixTheme.textStyles.body2.copy(fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MiuixTheme.colorScheme.onSurface),
            modifier = Modifier.fillMaxWidth().testTag(tag),
        )
    }
}

/** A small square mark as on the table rows of the design; the row or box around it takes the click. */
@Composable
internal fun CheckMark(checked: Boolean) {
    val accent = SkipiTheme.colors.accent
    val tick = SkipiTheme.colors.onAccent
    val border = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Canvas(Modifier.size(15.dp)) {
        val corner = CornerRadius(3.dp.toPx())
        if (checked) {
            drawRoundRect(accent, cornerRadius = corner)
            val stroke = 1.8.dp.toPx()
            drawLine(tick, Offset(size.width * 0.24f, size.height * 0.52f), Offset(size.width * 0.43f, size.height * 0.71f), stroke, StrokeCap.Round)
            drawLine(tick, Offset(size.width * 0.43f, size.height * 0.71f), Offset(size.width * 0.77f, size.height * 0.31f), stroke, StrokeCap.Round)
        } else {
            drawRoundRect(border, cornerRadius = corner, style = Stroke(1.2.dp.toPx()))
        }
    }
}

@Composable
internal fun ToolbarButton(
    text: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.clip(RoundedCornerShape(8.dp))
            .alpha(if (enabled) 1f else 0.45f)
            .background(if (primary) SkipiTheme.colors.accent else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (primary) SkipiTheme.colors.onAccent else MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun RoutingTableHeader() {
    Row(Modifier.fillMaxWidth().height(28.dp).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(CheckColumn))
        HeaderCell(stringResource(Res.string.routing_table_col_name), NameColumn)
        HeaderCell(stringResource(Res.string.routing_table_col_route), RouteColumn)
        HeaderCell(stringResource(Res.string.routing_table_col_port), PortColumn)
        HeaderCell(stringResource(Res.string.routing_table_col_protocol), ProtocolColumn)
        HeaderCell(stringResource(Res.string.routing_table_col_network), NetworkColumn)
        Text(stringResource(Res.string.routing_table_col_targets), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun HeaderCell(text: String, width: Dp) {
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.width(width), maxLines = 1)
}

@Composable
private fun RoutingTableRowView(
    entry: RoutingTableEntry,
    selected: Boolean,
    state: SkipiRoutingTableState,
    profileId: Int,
    controller: TrafficConfigEditorController,
    unappliedRules: List<String>,
) {
    val rule = entry.rule
    val row = entry.row
    val application = remember(rule.raw, unappliedRules) { rule.applicationStatus(unappliedRules) }
    val enabled = !rule.isDisabled
    val name = rule.remarks.ifBlank { stringResource(Res.string.routing_unnamed_rule) }
    val toggleLabel = stringResource(Res.string.routing_table_toggle).formatTemplate("name" to name)
    Row(
        Modifier.fillMaxWidth().height(36.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) SkipiTheme.colors.surfaceVariant else Color.Transparent)
            .clickable { state.select(entry) }
            .padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(CheckColumn).height(30.dp).clip(RoundedCornerShape(6.dp))
                .toggleable(value = enabled, role = Role.Checkbox) {
                    // The open rule is written from its draft, which would otherwise undo the switch.
                    if (selected && row != null) {
                        state.change(immediate = true) { draft -> draft.copy(enabled = !draft.enabled) }
                    } else {
                        controller.setRoutingRuleEnabled(profileId, entry.lineNumber, !enabled)
                    }
                }
                .semantics { contentDescription = toggleLabel }
                .testTag("routing-toggle-${entry.lineNumber}"),
            contentAlignment = Alignment.Center,
        ) {
            CheckMark(enabled)
        }
        val dim = Modifier.alpha(if (enabled) 1f else 0.45f)
        RowCell(name, NameColumn, dim, weight = FontWeight.Medium)
        Text(
            routeLabel(rule.policy),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = routeColor(rule.policy),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = dim.width(RouteColumn),
        )
        RowCell(row?.port.orEmpty(), PortColumn, dim)
        RowCell(row?.protocols.orEmpty().joinToString(", "), ProtocolColumn, dim)
        RowCell(row?.network.orEmpty(), NetworkColumn, dim)
        Row(dim.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkipiRuleApplicationBadge(application)
            Text(
                text = if (row == null) stringResource(Res.string.routing_table_complex_label) else (row.domains + row.ips + row.processes).joinToString(", "),
                fontSize = 11.5.sp,
                fontFamily = if (row == null) null else FontFamily.Monospace,
                color = if (row == null) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun RowCell(text: String, width: Dp, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal) {
    Text(text, fontSize = 12.5.sp, fontWeight = weight, color = MiuixTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.width(width).padding(end = 8.dp))
}

@Composable
private fun RoutingTableFinalRow(table: RoutingTable, selected: Boolean, onClick: () -> Unit) {
    val policy = table.finalRule?.policy ?: "PROXY"
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(SkipiTheme.colors.surfaceVariant))
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp).height(36.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (selected) SkipiTheme.colors.surfaceVariant else Color.Transparent)
                .clickable(onClick = onClick)
                .padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(CheckColumn))
            RowCell(stringResource(Res.string.routing_table_final), NameColumn, weight = FontWeight.Medium)
            Text(routeLabel(policy), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = routeColor(policy), maxLines = 1, modifier = Modifier.width(RouteColumn))
            Spacer(Modifier.width(PortColumn + ProtocolColumn + NetworkColumn))
            Text(stringResource(Res.string.routing_table_final_hint), fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, modifier = Modifier.weight(1f))
        }
    }
}

/** The three built-in routes read the same everywhere, as in the connection log; a server or group keeps its name. */
internal fun routeLabel(policy: String): String = when {
    policy.equals("PROXY", ignoreCase = true) -> "proxy"
    policy.equals("DIRECT", ignoreCase = true) -> "direct"
    policy.startsWith("REJECT", ignoreCase = true) -> "block"
    else -> policy
}

@Composable
internal fun routeColor(policy: String): Color {
    val isDark = SkipiTheme.colors.isDark
    return when {
        policy.equals("DIRECT", ignoreCase = true) -> StatusColorDefaults.pingFast(isDark)
        policy.startsWith("REJECT", ignoreCase = true) -> StatusColorDefaults.statusStopped(isDark)
        else -> ProtocolColorUtils.resolveProtocolColor(protocol = "VLESS", isDark = isDark)
    }
}

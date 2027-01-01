// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.config

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.app.config.TrafficConfigEditorController
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_close
import app.skipi.ui.resources.routing_table_col_network
import app.skipi.ui.resources.routing_table_col_port
import app.skipi.ui.resources.routing_table_col_protocol
import app.skipi.ui.resources.routing_table_complex_open
import app.skipi.ui.resources.routing_table_complex_text
import app.skipi.ui.resources.routing_table_complex_title
import app.skipi.ui.resources.common_delete
import app.skipi.ui.resources.routing_table_domains
import app.skipi.ui.resources.routing_table_domains_help
import app.skipi.ui.resources.routing_table_final
import app.skipi.ui.resources.routing_table_ips
import app.skipi.ui.resources.routing_table_ips_help
import app.skipi.ui.resources.routing_table_move_down
import app.skipi.ui.resources.routing_table_move_up
import app.skipi.ui.resources.routing_table_name
import app.skipi.ui.resources.routing_table_needs_condition
import app.skipi.ui.resources.routing_table_network_any
import app.skipi.ui.resources.routing_table_port_hint
import app.skipi.ui.resources.routing_table_processes
import app.skipi.ui.resources.routing_table_processes_help
import app.skipi.ui.resources.routing_table_rule
import app.skipi.ui.resources.routing_table_send_to
import app.skipi.ui.resources.routing_table_server_or_group
import app.skipi.ui.theme.SkipiTheme
import features.config.RoutingTable
import features.config.ShadowrocketRule
import features.config.TrafficConfigState
import org.jetbrains.compose.resources.stringResource
import app.skipi.ui.components.SkipiIcon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Free space on either side of a protocol choice. */
private val ProtocolRoom = 4.dp

private val KnownProtocols = listOf("http", "tls", "quic", "bittorrent")

@Composable
internal fun RoutingTableEditor(
    profile: TrafficConfigState,
    table: RoutingTable,
    state: SkipiRoutingTableState,
    controller: TrafficConfigEditorController,
    height: () -> Dp,
    onPickPolicy: (current: String) -> Unit,
    onEditRule: (ShadowrocketRule) -> Unit,
) {
    val draft = state.draft
    val index = table.entries.indexOfFirst { it.lineNumber == state.selectedLine }
    val savedRule = table.entries.getOrNull(index)?.rule
    Row(
        Modifier.fillMaxWidth()
            .layout { measurable, constraints ->
                val fixed = height().roundToPx()
                val placeable = measurable.measure(constraints.copy(minHeight = fixed, maxHeight = fixed))
                layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
            }
            .clip(RoundedCornerShape(12.dp)).background(SkipiTheme.colors.surface).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.width(400.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        state.isFinalSelected -> stringResource(Res.string.routing_table_final)
                        state.isComplex -> stringResource(Res.string.routing_table_complex_title)
                        else -> stringResource(Res.string.routing_table_rule)
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (state.selectedLine != null && !state.isFinalSelected) {
                    SmallAction(stringResource(Res.string.routing_table_move_up), enabled = index > 0) {
                        state.flushPending()
                        val to = table.entries[index - 1].lineNumber
                        controller.moveRoutingRule(profile.id, index, index - 1)
                        state.moved(to)
                    }
                    SmallAction(stringResource(Res.string.routing_table_move_down), enabled = index in 0 until table.entries.lastIndex) {
                        state.flushPending()
                        val to = table.entries[index + 1].lineNumber
                        controller.moveRoutingRule(profile.id, index, index + 1)
                        state.moved(to)
                    }
                    SmallAction(stringResource(Res.string.common_delete)) {
                        state.discardPending()
                        state.selectedLine?.let { controller.deleteRoutingRule(profile.id, it) }
                        state.close()
                    }
                }
                Box(
                    Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).clickable { state.close() }.testTag("routing-close"),
                    contentAlignment = Alignment.Center,
                ) {
                    SkipiIcon(MiuixIcons.Close, contentDescription = stringResource(Res.string.common_close), fallbackTint = MiuixTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
                }
            }

            if (state.isComplex) {
                Text(stringResource(Res.string.routing_table_complex_text), fontSize = 12.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                savedRule?.let { rule ->
                    Text("${rule.type} ${rule.value}", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = MiuixTheme.colorScheme.onSurface, maxLines = 6, overflow = TextOverflow.Ellipsis)
                    ToolbarButton(stringResource(Res.string.routing_table_complex_open), primary = true) { onEditRule(rule) }
                }
            } else {
                if (!state.isFinalSelected) {
                    Column(Modifier.fillMaxWidth()) {
                        FieldLabel(stringResource(Res.string.routing_table_name), Modifier.padding(bottom = 5.dp))
                        CompactField(draft.name, state.editorKey, "routing-name") { value -> state.change { it.copy(name = value) } }
                    }
                }
                Column(Modifier.fillMaxWidth()) {
                    FieldLabel(stringResource(Res.string.routing_table_send_to), Modifier.padding(bottom = 5.dp))
                    Segmented(
                        options = listOf("proxy" to "proxy", "direct" to "direct", "block" to "block"),
                        selected = when {
                            draft.policy.equals("PROXY", ignoreCase = true) -> "proxy"
                            draft.policy.equals("DIRECT", ignoreCase = true) -> "direct"
                            draft.policy.equals("REJECT", ignoreCase = true) -> "block"
                            else -> ""
                        },
                        selectedColor = routeColor(draft.policy),
                        tagPrefix = "routing-route-",
                    ) { key -> state.change(immediate = true) { it.copy(policy = when (key) { "direct" -> "DIRECT"; "block" -> "REJECT"; else -> "PROXY" }) } }
                    Row(Modifier.padding(top = 4.dp)) {
                        SmallAction(
                            text = stringResource(Res.string.routing_table_server_or_group) + draft.policy.takeUnless { it.uppercase() in setOf("PROXY", "DIRECT", "REJECT") }?.let { " ($it)" }.orEmpty(),
                        ) { onPickPolicy(draft.policy) }
                    }
                }

                if (!state.isFinalSelected) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            FieldLabel(stringResource(Res.string.routing_table_col_port), Modifier.padding(bottom = 5.dp))
                            CompactField(draft.port, state.editorKey, "routing-port", stringResource(Res.string.routing_table_port_hint)) { value -> state.change { it.copy(port = value) } }
                        }
                        Column(Modifier.weight(1.25f)) {
                            FieldLabel(stringResource(Res.string.routing_table_col_network), Modifier.padding(bottom = 5.dp))
                            Segmented(
                                options = listOf("" to stringResource(Res.string.routing_table_network_any), "tcp" to "tcp", "udp" to "udp"),
                                selected = draft.network,
                                selectedColor = routeColor(draft.policy),
                                tagPrefix = "routing-network-",
                            ) { key -> state.change(immediate = true) { it.copy(network = key) } }
                        }
                    }
                    Column(Modifier.fillMaxWidth()) {
                        FieldLabel(stringResource(Res.string.routing_table_col_protocol), Modifier.padding(bottom = 2.dp))
                        // Each choice has room around it, so its rounded click area does not cut the box; the row moves
                        // back by that room to keep the boxes under the label.
                        Row(
                            Modifier.offset(x = -ProtocolRoom),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            KnownProtocols.forEach { protocol ->
                                val checked = protocol in draft.protocols
                                Row(
                                    Modifier.clip(RoundedCornerShape(4.dp))
                                        .toggleable(value = checked, role = Role.Checkbox) {
                                            state.change(immediate = true) { it.copy(protocols = if (checked) it.protocols - protocol else it.protocols + protocol) }
                                        }
                                        .testTag("routing-protocol-$protocol")
                                        .padding(horizontal = ProtocolRoom, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    CheckMark(checked)
                                    Text(protocol, fontSize = 12.5.sp, color = MiuixTheme.colorScheme.onSurface, maxLines = 1)
                                }
                            }
                        }
                    }
                    if (!draft.hasConditions) {
                        Text(stringResource(Res.string.routing_table_needs_condition), fontSize = 11.5.sp, color = MiuixTheme.colorScheme.error)
                    }
                }
            }
        }

        if (!state.isComplex && !state.isFinalSelected) {
            Row(Modifier.weight(1f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ValuesBox(Modifier.weight(1f), stringResource(Res.string.routing_table_domains), stringResource(Res.string.routing_table_domains_help), "routing-domains", state, draft.domains) { values -> state.change { it.copy(domains = values) } }
                ValuesBox(Modifier.weight(1f), stringResource(Res.string.routing_table_ips), stringResource(Res.string.routing_table_ips_help), "routing-ips", state, draft.ips) { values -> state.change { it.copy(ips = values) } }
                ValuesBox(Modifier.weight(1f), stringResource(Res.string.routing_table_processes), stringResource(Res.string.routing_table_processes_help), "routing-processes", state, draft.processes) { values -> state.change { it.copy(processes = values) } }
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, modifier = modifier)
}

@Composable
private fun SmallAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(6.dp)).alpha(if (enabled) 1f else 0.4f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(text, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Segmented(options: List<Pair<String, String>>, selected: String, selectedColor: Color, tagPrefix: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(SkipiTheme.colors.surfaceVariant).padding(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEach { (key, label) ->
            val on = key == selected
            Box(
                Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(6.dp))
                    .background(if (on) SkipiTheme.colors.background else Color.Transparent)
                    .clickable { onSelect(key) }
                    .testTag(tagPrefix + key.ifEmpty { "any" }),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = if (on) selectedColor else MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp))
            }
        }
    }
}

/** One value per line; commas also separate, so a list pasted from v2rayN splits as it should. */
@Composable
private fun ValuesBox(
    modifier: Modifier,
    label: String,
    help: String,
    tag: String,
    state: SkipiRoutingTableState,
    values: List<String>,
    onValues: (List<String>) -> Unit,
) {
    val text = remember(state.editorKey) { TextFieldState(values.joinToString("\n")) }
    Column(modifier.fillMaxHeight()) {
        FieldLabel(label)
        // Two lines are reserved so that the three boxes start level whichever help wraps.
        Text(help, fontSize = 10.5.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.height(30.dp))
        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(SkipiTheme.colors.surfaceVariant).padding(8.dp)) {
            BasicTextField(
                state = text,
                lineLimits = TextFieldLineLimits.MultiLine(),
                inputTransformation = InputTransformation { onValues(asCharSequence().toString().split('\n', ',').map(String::trim).filter(String::isNotEmpty)) },
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = MiuixTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MiuixTheme.colorScheme.onSurface),
                modifier = Modifier.fillMaxSize().testTag(tag),
            )
        }
    }
}

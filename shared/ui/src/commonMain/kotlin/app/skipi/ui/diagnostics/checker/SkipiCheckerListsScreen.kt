// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.diagnostics.checker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.app.tools.checker.CheckerListUpdateState
import app.skipi.app.tools.checker.CheckerListsSnapshot
import app.skipi.ui.components.SkipiIcon
import app.skipi.ui.diagnostics.DiagnosticsPageScaffold
import app.skipi.ui.layout.pageScrollModifiers
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.checker_edit_lists
import app.skipi.ui.resources.checker_group_blocked
import app.skipi.ui.resources.checker_group_foreign
import app.skipi.ui.resources.checker_group_local
import app.skipi.ui.resources.checker_group_own
import app.skipi.ui.resources.checker_lists_add
import app.skipi.ui.resources.checker_lists_add_hint
import app.skipi.ui.resources.checker_lists_invalid
import app.skipi.ui.resources.checker_lists_reset
import app.skipi.ui.resources.checker_lists_services
import app.skipi.ui.resources.checker_lists_sites
import app.skipi.ui.resources.checker_lists_up_to_date
import app.skipi.ui.resources.checker_lists_update
import app.skipi.ui.resources.checker_lists_update_failed
import app.skipi.ui.resources.checker_lists_updated
import app.skipi.ui.resources.checker_lists_updating
import app.skipi.ui.resources.checker_lists_version
import app.skipi.ui.resources.common_delete
import app.skipi.ui.theme.SkipiTheme
import features.tools.reachability.CheckerSettings
import features.tools.reachability.ControlGroup
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * What the checker looks at: the services and control sites of the lists, each of which can be switched off, and the
 * user's own addresses, which can be added and deleted. The lists themselves come from the repository.
 */
@Composable
fun SkipiCheckerListsScreen(
    settings: CheckerSettings,
    lists: CheckerListsSnapshot?,
    listUpdate: CheckerListUpdateState,
    padding: PaddingValues,
    isWideScreen: Boolean,
    onBack: () -> Unit,
    onSettings: ((CheckerSettings) -> CheckerSettings) -> Unit,
    onUpdateLists: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    fun add() {
        val next = settings.withCustom(input)
        if (next == null) {
            invalid = true
        } else {
            onSettings { it.withCustom(input) ?: it }
            input = ""
            invalid = false
        }
    }

    DiagnosticsPageScaffold(
        title = stringResource(Res.string.checker_edit_lists),
        padding = padding,
        isWideScreen = isWideScreen,
        onBack = onBack,
    ) { listPadding, scrollBehavior ->
        LazyColumn(
            state = rememberLazyListState(),
            modifier = Modifier.fillMaxSize().pageScrollModifiers(scrollBehavior),
            contentPadding = listPadding,
        ) {
            item(key = "own") {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallTitle(stringResource(Res.string.checker_group_own), insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            value = input,
                            onValueChange = { input = it; invalid = false },
                            label = stringResource(Res.string.checker_lists_add_hint),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { add() }),
                        )
                        TextButton(text = stringResource(Res.string.checker_lists_add), onClick = { add() }, enabled = input.isNotBlank())
                    }
                    if (invalid) {
                        Text(
                            stringResource(Res.string.checker_lists_invalid),
                            fontSize = 12.sp,
                            color = SkipiTheme.colors.error,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    if (settings.custom.isNotEmpty()) {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                settings.custom.forEach { key ->
                                    ToggleRow(
                                        title = key.removePrefix("https://").removeSuffix("/"),
                                        enabled = settings.isEnabled(key),
                                        onEnabled = { on -> onSettings { it.withEnabled(key, on) } },
                                        onDelete = { onSettings { it.withoutCustom(key) } },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (lists != null) {
                item(key = "services") {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallTitle(stringResource(Res.string.checker_lists_services), insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp))
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                lists.services.forEach { service ->
                                    ToggleRow(service.name, settings.isEnabled(service.id), { on -> onSettings { it.withEnabled(service.id, on) } })
                                }
                            }
                        }
                    }
                }
                item(key = "sites") {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallTitle(
                            stringResource(Res.string.checker_lists_sites, lists.country.country.label()) + " · " +
                                stringResource(Res.string.checker_lists_version, lists.country.version),
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        )
                        for (group in ControlGroup.entries) {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(vertical = 4.dp)) {
                                    Text(
                                        group.title(),
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                    )
                                    lists.country.sites(group).forEach { site ->
                                        ToggleRow(site, settings.isEnabled(site), { on -> onSettings { it.withEnabled(site, on) } })
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item(key = "actions") {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CheckerPrimaryButton(
                        text = stringResource(if (listUpdate.running) Res.string.checker_lists_updating else Res.string.checker_lists_update),
                        onClick = onUpdateLists,
                        enabled = !listUpdate.running,
                        primary = false,
                    )
                    listUpdate.last?.let { last ->
                        Text(
                            when {
                                last.updated > 0 -> stringResource(Res.string.checker_lists_updated, last.updated)
                                last.failed -> stringResource(Res.string.checker_lists_update_failed)
                                else -> stringResource(Res.string.checker_lists_up_to_date)
                            },
                            fontSize = 12.sp,
                            color = if (last.failed) SkipiTheme.colors.warning else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    TextButton(text = stringResource(Res.string.checker_lists_reset), onClick = { onSettings { it.reset() } })
                }
            }
        }
    }
}

@Composable
private fun ControlGroup.title(): String = stringResource(
    when (this) {
        ControlGroup.Local -> Res.string.checker_group_local
        ControlGroup.Foreign -> Res.string.checker_group_foreign
        ControlGroup.Blocked -> Res.string.checker_group_blocked
    },
)

@Composable
private fun ToggleRow(title: String, enabled: Boolean, onEnabled: (Boolean) -> Unit, onDelete: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            fontSize = 15.sp,
            color = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                SkipiIcon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(Res.string.common_delete),
                    fallbackTint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Switch(checked = enabled, onCheckedChange = onEnabled)
    }
}

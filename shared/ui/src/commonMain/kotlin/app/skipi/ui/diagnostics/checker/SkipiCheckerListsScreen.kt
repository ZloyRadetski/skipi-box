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
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PushPin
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
import app.skipi.ui.resources.checker_pin
import app.skipi.ui.resources.checker_unpin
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
 * What the checker looks at: the services of the list, each of which can be switched off; the control sites of the
 * country, which can be deleted and added to for each country apart; and the user's own addresses. A site (own or
 * of the country) is pinned here to show as a tile beside the services.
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
    val onPin: (String, Boolean) -> Unit = { site, pinned -> onSettings { it.withPinned(site, pinned) } }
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
                                        pinned = settings.isPinned(key),
                                        onPin = { pinned -> onPin(key, pinned) },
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
                                    ToggleRow(
                                        title = service.name,
                                        enabled = settings.isEnabled(service.id),
                                        onEnabled = { on -> onSettings { it.withEnabled(service.id, on) } },
                                        pinned = settings.isServicePinned(service.id),
                                        onPin = { pinned -> onSettings { it.withServicePinned(service.id, pinned) } },
                                    )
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
                        val country = lists.country.country
                        val edited = settings.edit(lists.country)
                        for (group in ControlGroup.entries) {
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(vertical = 4.dp)) {
                                    Text(
                                        group.title(),
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                    )
                                    edited.sites(group).forEach { site ->
                                        SiteRow(
                                            site = site,
                                            pinned = settings.isPinned(site),
                                            onPin = { pinned -> onPin(site, pinned) },
                                            onDelete = { onSettings { it.withoutSite(country, site) } },
                                        )
                                    }
                                    AddSiteRow { input ->
                                        val valid = settings.withSite(country, group, input) != null
                                        if (valid) onSettings { s -> s.withSite(country, group, input) ?: s }
                                        valid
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

/** A control site: it can be pinned, or taken out of the country's list. */
@Composable
private fun SiteRow(site: String, pinned: Boolean, onPin: (Boolean) -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            site.removePrefix("https://").removeSuffix("/"),
            fontSize = 15.sp,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        PinButton(pinned, onPin)
        IconButton(onClick = onDelete) {
            SkipiIcon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(Res.string.common_delete),
                fallbackTint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Pins a site to the tiles or unpins it; a pinned one shows a filled pin in the accent color. */
@Composable
private fun PinButton(pinned: Boolean, onPin: (Boolean) -> Unit) {
    IconButton(onClick = { onPin(!pinned) }) {
        SkipiIcon(
            imageVector = if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
            contentDescription = stringResource(if (pinned) Res.string.checker_unpin else Res.string.checker_pin),
            fallbackTint = if (pinned) SkipiTheme.colors.accent else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A field at the end of a group; [onAdd] says whether the address was taken. */
@Composable
private fun AddSiteRow(onAdd: (String) -> Boolean) {
    var input by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    fun add() {
        if (onAdd(input)) input = "" else invalid = true
    }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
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
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    enabled: Boolean,
    onEnabled: (Boolean) -> Unit,
    onDelete: (() -> Unit)? = null,
    pinned: Boolean = false,
    onPin: ((Boolean) -> Unit)? = null,
) {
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
        if (onPin != null) PinButton(pinned, onPin)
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

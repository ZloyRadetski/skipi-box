// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.diagnostics.checker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import app.skipi.ui.resources.checker_pick_other
import app.skipi.ui.resources.checker_pick_servers
import app.skipi.ui.resources.proxy_editor_strategy_group_no_servers
import app.skipi.ui.resources.proxy_editor_strategy_group_selected_servers_summary
import app.skipi.ui.server.editor.SkipiStrategyGroupMemberSelectorScreen
import app.skipi.ui.resources.checker_pick_hint
import app.skipi.ui.resources.checker_scope_picked
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import app.skipi.ui.resources.checker_lists_add
import app.skipi.ui.resources.checker_search_add_hint
import app.skipi.ui.resources.checker_search_add_invalid
import app.skipi.ui.resources.common_delete
import top.yukonga.miuix.kmp.basic.TextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.app.home.ProxyServerSummary
import app.skipi.app.tools.checker.SearchOutcome
import app.skipi.app.tools.checker.ServerSearchGroups
import app.skipi.app.tools.checker.ServerSearchState
import app.skipi.ui.components.SkipiIcon
import app.skipi.ui.components.SkipiMenu
import app.skipi.ui.components.SkipiMenuItem
import app.skipi.ui.components.SkipiMenuSection
import app.skipi.ui.diagnostics.DiagnosticsPageScaffold
import app.skipi.ui.layout.pageScrollModifiers
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.tools_speed_ms
import app.skipi.ui.resources.checker_connect
import app.skipi.ui.resources.checker_group_blocked
import app.skipi.ui.resources.checker_group_foreign
import app.skipi.ui.resources.checker_group_local
import app.skipi.ui.resources.checker_group_own
import app.skipi.ui.resources.checker_lists_services
import app.skipi.ui.resources.checker_no_servers
import app.skipi.ui.resources.checker_scope_all
import app.skipi.ui.resources.checker_scope_group
import app.skipi.ui.resources.checker_scope_marked
import app.skipi.ui.resources.checker_search_fits
import app.skipi.ui.resources.checker_search_misses
import app.skipi.ui.resources.checker_search_missing
import app.skipi.ui.resources.checker_search_needs_target
import app.skipi.ui.resources.checker_search_new
import app.skipi.ui.resources.checker_search_none
import app.skipi.ui.resources.checker_search_note
import app.skipi.ui.resources.checker_search_progress
import app.skipi.ui.resources.checker_search_silent
import app.skipi.ui.resources.checker_search_start
import app.skipi.ui.resources.checker_search_title
import app.skipi.ui.resources.checker_search_what
import app.skipi.ui.resources.checker_search_where
import app.skipi.ui.resources.checker_stop
import features.tools.reachability.CheckAddress
import features.tools.reachability.CheckerService
import features.tools.reachability.CountryList
import app.skipi.ui.theme.SkipiTheme
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Where a search choice comes from; the chooser shows the groups in this order. */
enum class SearchChoiceGroup { Services, Own, Blocked, Foreign, Local }

/** Something the search can look for: a service of the list or a web address. */
data class SearchChoice(
    val id: String,
    val title: String,
    val group: SearchChoiceGroup = SearchChoiceGroup.Services,
    /** One of the user's own addresses: it can be taken away from here. */
    val removable: Boolean = false,
)

/**
 * The search choices: the enabled services, the user's own and pinned web addresses, then the web sites of the
 * [country]'s list as the user edited it (blocked, foreign, local). A server can only be asked about web addresses;
 * each address is offered once, in its first group.
 */
fun searchChoices(
    services: List<CheckerService>,
    custom: List<String>,
    isEnabled: (String) -> Boolean,
    pinned: List<String> = emptyList(),
    country: CountryList? = null,
): List<SearchChoice> {
    val seen = HashSet<String>()
    fun sites(group: SearchChoiceGroup, keys: List<String>) = keys.mapNotNull { key ->
        val web = CheckAddress.parse(key) as? CheckAddress.Web ?: return@mapNotNull null
        if (seen.add(web.key)) SearchChoice(key, web.host, group, removable = group == SearchChoiceGroup.Own && key in custom) else null
    }
    return services.filter { isEnabled(it.id) }.map { SearchChoice(it.id, it.name) } +
        sites(SearchChoiceGroup.Own, (custom + pinned).distinct().filter(isEnabled)) +
        sites(SearchChoiceGroup.Blocked, country?.blocked.orEmpty()) +
        sites(SearchChoiceGroup.Foreign, country?.foreign.orEmpty()) +
        sites(SearchChoiceGroup.Local, country?.local.orEmpty())
}

/**
 * Finds servers through which the chosen services work. On a phone it is two steps (choose, then results); on a wide
 * window the choice stays on the left beside the results.
 */
@Composable
fun SkipiCheckerSearchScreen(
    state: ServerSearchState,
    choices: List<SearchChoice>,
    /** What was looked for last time, or the service the user came for. */
    initialChoice: Set<String>,
    scopes: List<CheckerServerScope>,
    /** The scope chosen when the screen opens: the marked servers when the user came with them. */
    initialScope: String?,
    servers: List<ProxyServerSummary>,
    padding: PaddingValues,
    isWideScreen: Boolean,
    onBack: () -> Unit,
    onSearch: (serverIds: List<Int>, choiceIds: Set<String>) -> Unit,
    onStop: () -> Unit,
    onNewSearch: () -> Unit,
    onConnect: (serverId: Int) -> Unit,
    /** Keeps a domain the user typed (among the own addresses, chosen for the search); false when it cannot be searched for. */
    onAddAddress: (input: String) -> Boolean,
    onRemoveAddress: (key: String) -> Unit,
    /** Keeps what is chosen, so it is there when the user comes back. */
    onChoiceChange: (Set<String>) -> Unit,
    /** Keeps the servers picked one by one (the [CheckerServerScope.PickedId] scope shows them). */
    onPickedServers: (Set<Int>) -> Unit,
    /** Keeps where the search looks. */
    onScopeChange: (String) -> Unit,
    /** Hands the system back gesture to the server picker while it is open (Android). */
    platformBackHandler: @Composable (onBack: () -> Unit) -> Unit = {},
) {
    var chosen by remember { mutableStateOf(initialChoice.filter { id -> choices.any { it.id == id } }.toSet()) }
    fun choose(next: Set<String>) {
        chosen = next
        onChoiceChange(next)
    }
    var scopeId by remember { mutableStateOf(initialScope ?: scopes.firstOrNull()?.id) }
    val scope = scopes.firstOrNull { it.id == scopeId } ?: scopes.firstOrNull()
    val started = state.total > 0
    var picking by remember { mutableStateOf(false) }
    if (picking) {
        // The balancer's server picker: the same sections, rows and header ticks.
        SkipiStrategyGroupMemberSelectorScreen(
            padding = padding,
            groups = checkerPickerGroups(servers, scopes, stringResource(Res.string.checker_pick_other)),
            selectedServerIds = scopes.firstOrNull { it.id == CheckerServerScope.PickedId }?.serverIds.orEmpty(),
            title = stringResource(Res.string.checker_pick_servers),
            isWideScreen = isWideScreen,
            flagContainerColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.07f),
            flagFallbackTint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.85f),
            selectedSummary = { count -> stringResource(Res.string.proxy_editor_strategy_group_selected_servers_summary, count) },
            emptyGroupMessage = stringResource(Res.string.proxy_editor_strategy_group_no_servers),
            onSave = { ids, _ ->
                onPickedServers(ids.toSet())
                picking = false
            },
            platformBackHandler = platformBackHandler,
        )
        return
    }

    DiagnosticsPageScaffold(
        title = stringResource(Res.string.checker_search_title),
        padding = padding,
        isWideScreen = isWideScreen,
        onBack = onBack,
    ) { listPadding, scrollBehavior ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 760.dp
            val chooser: @Composable (Modifier) -> Unit = { modifier ->
                SearchChooser(
                    choices = choices,
                    chosen = chosen,
                    onToggle = { id -> choose(if (id in chosen) chosen - id else chosen + id) },
                    onAdd = { input ->
                        val key = (CheckAddress.parse(input) as? CheckAddress.Web)?.key
                        if (key != null && onAddAddress(input)) {
                            chosen = chosen + key
                            true
                        } else {
                            false
                        }
                    },
                    onRemove = { key ->
                        chosen = chosen - key
                        onRemoveAddress(key)
                    },
                    scopes = scopes,
                    scope = scope,
                    onScope = { id ->
                        scopeId = id
                        onScopeChange(id)
                    },
                    onPickServers = { picking = true },
                    running = state.running,
                    onSearch = { scope?.let { onSearch(it.serverIds, chosen) } },
                    modifier = modifier,
                )
            }
            LazyColumn(
                state = rememberLazyListState(),
                modifier = Modifier.fillMaxSize().pageScrollModifiers(scrollBehavior),
                contentPadding = listPadding,
            ) {
                item(key = "body") {
                    if (wide) {
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            chooser(Modifier.width(320.dp))
                            Column(Modifier.weight(1f)) {
                                if (started) SearchResults(state, servers, onStop, onConnect, onNewSearch = null)
                            }
                        }
                    } else if (started) {
                        Column(Modifier.padding(top = 12.dp)) { SearchResults(state, servers, onStop, onConnect, onNewSearch) }
                    } else {
                        chooser(Modifier.fillMaxWidth().padding(top = 12.dp))
                    }
                }
                item(key = "note") {
                    Text(
                        stringResource(Res.string.checker_search_note),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchChooser(
    choices: List<SearchChoice>,
    chosen: Set<String>,
    onToggle: (String) -> Unit,
    onAdd: (String) -> Boolean,
    onRemove: (String) -> Unit,
    scopes: List<CheckerServerScope>,
    scope: CheckerServerScope?,
    onScope: (String) -> Unit,
    onPickServers: () -> Unit,
    running: Boolean,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallTitle(stringResource(Res.string.checker_search_what), insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                choices.groupBy { it.group }.forEach { (group, inGroup) ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            group.title(),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            inGroup.forEach { choice ->
                                ChoiceChip(
                                    title = choice.title,
                                    selected = choice.id in chosen,
                                    onClick = { onToggle(choice.id) },
                                    onRemove = if (choice.removable) ({ onRemove(choice.id) }) else null,
                                )
                            }
                        }
                    }
                }
                AddAddressRow(onAdd)
            }
        }
        SmallTitle(stringResource(Res.string.checker_search_where), insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp))
        ScopePicker(scopes, scope, onScope)
        if (scope?.id == CheckerServerScope.PickedId) {
            CheckerPrimaryButton(
                text = stringResource(Res.string.checker_pick_servers),
                onClick = onPickServers,
                primary = false,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            if (scope.serverIds.isEmpty()) {
                Text(
                    stringResource(Res.string.checker_pick_hint),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
        val ready = chosen.isNotEmpty() && scope != null && scope.serverIds.isNotEmpty() && !running
        if (chosen.isEmpty()) {
            Text(
                stringResource(Res.string.checker_search_needs_target),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        CheckerPrimaryButton(
            text = stringResource(Res.string.checker_search_start),
            onClick = onSearch,
            enabled = ready,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
        )
    }
}

@Composable
private fun SearchChoiceGroup.title(): String = stringResource(
    when (this) {
        SearchChoiceGroup.Services -> Res.string.checker_lists_services
        SearchChoiceGroup.Own -> Res.string.checker_group_own
        SearchChoiceGroup.Blocked -> Res.string.checker_group_blocked
        SearchChoiceGroup.Foreign -> Res.string.checker_group_foreign
        SearchChoiceGroup.Local -> Res.string.checker_group_local
    },
)

/** A choice that is on or off: on, it takes the accent's tint and a tick. */
@Composable
private fun ChoiceChip(title: String, selected: Boolean, onClick: () -> Unit, onRemove: (() -> Unit)? = null) {
    val accent = SkipiTheme.colors.accent
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.18f) else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(start = 12.dp, end = if (onRemove != null) 4.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (selected) {
            SkipiIcon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            title,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onRemove != null) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                SkipiIcon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(Res.string.common_delete),
                    fallbackTint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/** A field for a domain of the user's own: it is kept with the own addresses and chosen. */
@Composable
private fun AddAddressRow(onAdd: (String) -> Boolean) {
    var input by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    fun add() {
        if (input.isBlank()) return
        if (onAdd(input)) input = "" else invalid = true
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextField(
                value = input,
                onValueChange = { input = it; invalid = false },
                label = stringResource(Res.string.checker_search_add_hint),
                singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
            )
            TextButton(text = stringResource(Res.string.checker_lists_add), onClick = { add() }, enabled = input.isNotBlank())
        }
        if (invalid) {
            Text(
                stringResource(Res.string.checker_search_add_invalid),
                fontSize = 12.sp,
                color = SkipiTheme.colors.error,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun CheckerServerScope.title(): String = when (id) {
    CheckerServerScope.MarkedId -> stringResource(Res.string.checker_scope_marked, serverIds.size)
    CheckerServerScope.AllId -> stringResource(Res.string.checker_scope_all, serverIds.size)
    CheckerServerScope.PickedId -> stringResource(Res.string.checker_scope_picked, serverIds.size)
    else -> stringResource(Res.string.checker_scope_group, title.orEmpty(), serverIds.size)
}

@Composable
private fun ScopePicker(scopes: List<CheckerServerScope>, scope: CheckerServerScope?, onScope: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .clickable(enabled = scopes.isNotEmpty()) { open = true }
                .heightIn(min = 52.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                scope?.title() ?: stringResource(Res.string.checker_no_servers),
                fontSize = 15.sp,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("▾", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        SkipiMenu(
            expanded = open,
            onDismissRequest = { open = false },
            sections = listOf(
                SkipiMenuSection(
                    scopes.map { option ->
                        SkipiMenuItem(title = option.title(), selected = option.id == scope?.id, key = option.id, onClick = { onScope(option.id) })
                    },
                ),
            ),
            closeOnSelection = true,
            alignToAnchorStart = true,
        )
    }
}

@Composable
private fun SearchResults(
    state: ServerSearchState,
    servers: List<ProxyServerSummary>,
    onStop: () -> Unit,
    onConnect: (Int) -> Unit,
    onNewSearch: (() -> Unit)?,
) {
    val groups = ServerSearchGroups.of(state.results)
    val names = state.targets.associate { it.id to it.title }
    var showMisses by remember { mutableStateOf(false) }
    var showSilent by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    state.targets.joinToString(" · ") { it.title },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(Res.string.checker_search_progress, state.results.size, state.total),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                CheckerProgressBar(state.results.size.toFloat() / state.total.coerceAtLeast(1))
                if (state.running) {
                    TextButton(text = stringResource(Res.string.checker_stop), onClick = onStop, modifier = Modifier.fillMaxWidth())
                } else if (onNewSearch != null) {
                    TextButton(text = stringResource(Res.string.checker_search_new), onClick = onNewSearch, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        SmallTitle(stringResource(Res.string.checker_search_fits, groups.fits.size), insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp))
        val fits = searchRows(groups.fits, servers)
        if (fits.isEmpty()) {
            Text(
                stringResource(Res.string.checker_search_none),
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        } else {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    fits.forEach { row ->
                        ResultRow(row, detail = "${(row.outcome as SearchOutcome.Fits).millis} ${stringResource(Res.string.tools_speed_ms)}") {
                            TextButton(text = stringResource(Res.string.checker_connect), onClick = { onConnect(row.serverId) })
                        }
                    }
                }
            }
        }
        if (groups.misses.isNotEmpty()) {
            CollapsibleHeader(stringResource(Res.string.checker_search_misses, groups.misses.size), showMisses, { showMisses = !showMisses })
            if (showMisses) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        searchRows(groups.misses, servers).forEach { row ->
                            val missing = (row.outcome as SearchOutcome.Misses).missing.joinToString(", ") { names[it] ?: it }
                            ResultRow(row, detail = stringResource(Res.string.checker_search_missing, missing))
                        }
                    }
                }
            }
        }
        if (groups.silent.isNotEmpty()) {
            CollapsibleHeader(stringResource(Res.string.checker_search_silent, groups.silent.size), showSilent, { showSilent = !showSilent })
            if (showSilent) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 4.dp)) { searchRows(groups.silent, servers).forEach { ResultRow(it, detail = null) } }
                }
            }
        }
    }
}

@Composable
private fun ResultRow(row: SearchRow, detail: String?, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!row.flag.isNullOrBlank()) Text(row.flag, fontSize = 16.sp)
        Column(Modifier.weight(1f)) {
            Text(
                row.title,
                fontSize = 15.sp,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) {
                Text(detail, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        action?.invoke()
    }
}

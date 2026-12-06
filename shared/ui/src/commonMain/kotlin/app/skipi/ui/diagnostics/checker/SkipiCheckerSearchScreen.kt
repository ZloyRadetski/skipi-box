// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.diagnostics.checker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.app.home.ProxyServerSummary
import app.skipi.app.tools.checker.SearchOutcome
import app.skipi.app.tools.checker.ServerSearchGroups
import app.skipi.app.tools.checker.ServerSearchState
import app.skipi.ui.components.SkipiMenu
import app.skipi.ui.components.SkipiMenuItem
import app.skipi.ui.components.SkipiMenuSection
import app.skipi.ui.diagnostics.DiagnosticsPageScaffold
import app.skipi.ui.layout.pageScrollModifiers
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.tools_speed_ms
import app.skipi.ui.resources.checker_connect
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
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Something the search can look for: a service of the list or a web address of the user's own. */
data class SearchChoice(val id: String, val title: String)

/**
 * The search choices: enabled services, then the user's own and the pinned web addresses (a server can only be asked
 * about those).
 */
fun searchChoices(
    services: List<CheckerService>,
    custom: List<String>,
    isEnabled: (String) -> Boolean,
    pinned: List<String> = emptyList(),
): List<SearchChoice> =
    services.filter { isEnabled(it.id) }.map { SearchChoice(it.id, it.name) } +
        (custom + pinned).distinct().filter(isEnabled).mapNotNull { key ->
            (CheckAddress.parse(key) as? CheckAddress.Web)?.let { SearchChoice(key, it.host) }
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
) {
    var chosen by remember { mutableStateOf(initialChoice.filter { id -> choices.any { it.id == id } }.toSet()) }
    var scopeId by remember { mutableStateOf(initialScope ?: scopes.firstOrNull()?.id) }
    val scope = scopes.firstOrNull { it.id == scopeId } ?: scopes.firstOrNull()
    val started = state.total > 0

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
                    onToggle = { id -> chosen = if (id in chosen) chosen - id else chosen + id },
                    scopes = scopes,
                    scope = scope,
                    onScope = { scopeId = it },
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

@Composable
private fun SearchChooser(
    choices: List<SearchChoice>,
    chosen: Set<String>,
    onToggle: (String) -> Unit,
    scopes: List<CheckerServerScope>,
    scope: CheckerServerScope?,
    onScope: (String) -> Unit,
    running: Boolean,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallTitle(stringResource(Res.string.checker_search_what), insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                choices.forEach { choice ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggle(choice.id) }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            choice.title,
                            fontSize = 15.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Checkbox(state = ToggleableState(choice.id in chosen), onClick = { onToggle(choice.id) })
                    }
                }
            }
        }
        SmallTitle(stringResource(Res.string.checker_search_where), insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp))
        ScopePicker(scopes, scope, onScope)
        val ready = chosen.isNotEmpty() && scope != null && !running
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
private fun CheckerServerScope.title(): String = when (id) {
    CheckerServerScope.MarkedId -> stringResource(Res.string.checker_scope_marked, serverIds.size)
    CheckerServerScope.AllId -> stringResource(Res.string.checker_scope_all, serverIds.size)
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

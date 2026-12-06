// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.diagnostics.checker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.app.tools.checker.ConnectionCheckState
import app.skipi.app.tools.checker.ConnectionReport
import features.tools.reachability.CheckAddress
import app.skipi.app.tools.checker.SiteCheck
import app.skipi.ui.components.NavigationIcon
import app.skipi.ui.components.SkipiMenu
import app.skipi.ui.components.SkipiMenuIcons
import app.skipi.ui.components.onSecondaryClick
import app.skipi.ui.components.SkipiMenuItem
import app.skipi.ui.components.SkipiMenuSection
import app.skipi.ui.diagnostics.DiagnosticsPageScaffold
import app.skipi.ui.layout.pageScrollModifiers
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.checker_check
import app.skipi.ui.resources.checker_checking
import app.skipi.ui.resources.checker_column_direct
import app.skipi.ui.resources.checker_column_vpn
import app.skipi.ui.resources.checker_current_server
import app.skipi.ui.resources.checker_details
import app.skipi.ui.resources.checker_direct_score
import app.skipi.ui.resources.checker_edit_lists
import app.skipi.ui.resources.checker_failed
import app.skipi.ui.resources.checker_find_server
import app.skipi.ui.resources.checker_find_server_for
import app.skipi.ui.resources.checker_group_blocked
import app.skipi.ui.resources.checker_group_foreign
import app.skipi.ui.resources.checker_group_local
import app.skipi.ui.resources.checker_group_own
import app.skipi.ui.resources.checker_running
import app.skipi.ui.resources.checker_unpin
import app.skipi.ui.resources.checker_idle_summary
import app.skipi.ui.resources.checker_idle_title
import app.skipi.ui.resources.checker_services_title
import app.skipi.ui.resources.checker_stop
import app.skipi.ui.resources.checker_title
import app.skipi.ui.resources.checker_tun_note
import app.skipi.ui.resources.checker_verdict_blacklist
import app.skipi.ui.resources.checker_verdict_blacklist_summary
import app.skipi.ui.resources.checker_verdict_no_internet
import app.skipi.ui.resources.checker_verdict_no_internet_summary
import app.skipi.ui.resources.checker_verdict_open
import app.skipi.ui.resources.checker_verdict_open_summary
import app.skipi.ui.resources.checker_verdict_unclear
import app.skipi.ui.resources.checker_verdict_unclear_summary
import app.skipi.ui.resources.checker_verdict_whitelist
import app.skipi.ui.resources.checker_verdict_whitelist_summary
import app.skipi.ui.resources.checker_vpn_off
import app.skipi.ui.resources.checker_warning
import app.skipi.ui.theme.SkipiTheme
import features.tools.reachability.CheckerCountry
import features.tools.reachability.ControlGroup
import features.tools.reachability.GroupScore
import features.tools.reachability.NetworkVerdict
import features.tools.reachability.ReachabilityPolicy
import features.tools.reachability.ServiceStatus
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The checker of the current connection: how the network filters (judged on the direct path), which services work
 * over the connection apps use, and every site both ways. A failing service leads to the server search.
 */
@Composable
fun SkipiCheckerScreen(
    state: ConnectionCheckState,
    /** The chosen country; null until the first check detects it. */
    country: CheckerCountry?,
    /** The server the tunnel runs through; null when it is off. */
    currentServer: String?,
    /** The host can only connect, not open sites, on the direct path (Desktop in TUN mode). */
    directIsConnectOnly: Boolean,
    padding: androidx.compose.foundation.layout.PaddingValues,
    isWideScreen: Boolean,
    onBack: () -> Unit,
    onCheck: () -> Unit,
    onStop: () -> Unit,
    onCountry: (CheckerCountry) -> Unit,
    /** Opens the server search, with a service already chosen when given. */
    onFindServer: (serviceId: String?) -> Unit,
    onEditLists: () -> Unit,
    /** Sites shown as tiles beside the services. */
    pinned: List<String>,
    onPin: (site: String, pinned: Boolean) -> Unit,
) {
    DiagnosticsPageScaffold(
        title = stringResource(Res.string.checker_title),
        padding = padding,
        isWideScreen = isWideScreen,
        onBack = onBack,
        actions = {
            NavigationIcon(
                onClick = onEditLists,
                imageVector = Icons.Rounded.EditNote,
                contentDescription = stringResource(Res.string.checker_edit_lists),
            )
        },
    ) { listPadding, scrollBehavior ->
        LazyColumn(
            state = rememberLazyListState(),
            modifier = Modifier.fillMaxSize().pageScrollModifiers(scrollBehavior),
            contentPadding = listPadding,
        ) {
            item(key = "content") {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    val wide = maxWidth >= 760.dp
                    val summary: @Composable (Modifier) -> Unit = { modifier ->
                        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CheckerHeader(country ?: state.report?.country, currentServer, onCountry)
                            VerdictCard(state, onCheck, onStop)
                            state.report?.let { report -> ServiceTiles(report, pinned, onFindServer, onPin) }
                            CheckerPrimaryButton(
                                text = stringResource(Res.string.checker_find_server),
                                onClick = { onFindServer(null) },
                                primary = false,
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            )
                        }
                    }
                    if (wide) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            summary(Modifier.weight(1f))
                            Column(Modifier.weight(1f)) {
                                state.report?.let { SiteDetails(it, initiallyExpanded = true) }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            summary(Modifier.fillMaxWidth())
                            state.report?.let { SiteDetails(it, initiallyExpanded = false) }
                        }
                    }
                }
            }
            item(key = "notes") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (directIsConnectOnly) Note(stringResource(Res.string.checker_tun_note))
                    Note(stringResource(Res.string.checker_warning))
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
}

/** The country to judge by, which opens a choice, and the server the check goes through. */
@Composable
private fun CheckerHeader(country: CheckerCountry?, currentServer: String?, onCountry: (CheckerCountry) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    .clickable { choosing = true }
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val shown = country ?: CheckerCountry.Russia
                Text(shown.flag(), fontSize = 16.sp)
                Text(
                    if (country == null) "${shown.label()}?" else shown.label(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text("▾", fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            SkipiMenu(
                expanded = choosing,
                onDismissRequest = { choosing = false },
                sections = listOf(
                    SkipiMenuSection(
                        CheckerCountry.entries.map { option ->
                            SkipiMenuItem(
                                title = "${option.flag()}  ${option.label()}",
                                selected = option == country,
                                key = option.code,
                                onClick = { onCountry(option) },
                            )
                        },
                    ),
                ),
                closeOnSelection = true,
                alignToAnchorStart = true,
            )
        }
        Text(
            text = if (currentServer != null) {
                stringResource(Res.string.checker_current_server, currentServer)
            } else {
                stringResource(Res.string.checker_vpn_off)
            },
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun VerdictCard(state: ConnectionCheckState, onCheck: () -> Unit, onStop: () -> Unit) {
    val report = state.report
    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val (title, summary, color) = when {
                state.running -> Triple(stringResource(Res.string.checker_running), "", MiuixTheme.colorScheme.onSurface)
                report != null -> Triple(report.verdict.title(), report.verdict.summary(), report.verdict.color())
                state.failure != null -> Triple(stringResource(Res.string.checker_failed), state.failure.orEmpty(), SkipiTheme.colors.error)
                else -> Triple(
                    stringResource(Res.string.checker_idle_title),
                    stringResource(Res.string.checker_idle_summary),
                    MiuixTheme.colorScheme.onSurface,
                )
            }
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = color, textAlign = TextAlign.Center)
            if (summary.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    summary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
            if (report != null && !state.running) {
                Spacer(Modifier.height(8.dp))
                Text(
                    report.scoreLine(),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(16.dp))
            val progress = state.progress
            if (state.running) {
                // Before the first answer the lists and the country are still being read: the bar waits at the start.
                CheckerProgressBar(progress?.let { it.done.toFloat() / it.total.coerceAtLeast(1) } ?: 0f)
                if (progress != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(Res.string.checker_checking, progress.done, progress.total),
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                CheckerPrimaryButton(stringResource(Res.string.checker_stop), onStop, primary = false)
            } else {
                CheckerPrimaryButton(stringResource(Res.string.checker_check), onCheck)
            }
        }
    }
}

@Composable
private fun NetworkVerdict.title(): String = stringResource(
    when (this) {
        NetworkVerdict.Open -> Res.string.checker_verdict_open
        NetworkVerdict.Blacklist -> Res.string.checker_verdict_blacklist
        NetworkVerdict.Whitelist -> Res.string.checker_verdict_whitelist
        NetworkVerdict.NoInternet -> Res.string.checker_verdict_no_internet
        NetworkVerdict.Unclear -> Res.string.checker_verdict_unclear
    },
)

@Composable
private fun NetworkVerdict.summary(): String = stringResource(
    when (this) {
        NetworkVerdict.Open -> Res.string.checker_verdict_open_summary
        NetworkVerdict.Blacklist -> Res.string.checker_verdict_blacklist_summary
        NetworkVerdict.Whitelist -> Res.string.checker_verdict_whitelist_summary
        NetworkVerdict.NoInternet -> Res.string.checker_verdict_no_internet_summary
        NetworkVerdict.Unclear -> Res.string.checker_verdict_unclear_summary
    },
)

@Composable
private fun NetworkVerdict.color() = when (this) {
    NetworkVerdict.Open -> SkipiTheme.colors.success
    NetworkVerdict.Blacklist, NetworkVerdict.Unclear -> SkipiTheme.colors.warning
    NetworkVerdict.Whitelist, NetworkVerdict.NoInternet -> SkipiTheme.colors.error
}

@Composable
private fun ConnectionReport.scoreLine(): String {
    fun score(group: ControlGroup) = scores[group] ?: GroupScore(0, 0)
    val local = score(ControlGroup.Local)
    val foreign = score(ControlGroup.Foreign)
    val blocked = score(ControlGroup.Blocked)
    return stringResource(
        Res.string.checker_direct_score,
        local.reached, local.total, foreign.reached, foreign.total, blocked.reached, blocked.total,
    )
}

/** Two tiles a row; tapping one shows why it fails and offers a server where it works. */
@Composable
private fun ServiceTiles(
    report: ConnectionReport,
    pinned: List<String>,
    onFindServer: (String?) -> Unit,
    onPin: (String, Boolean) -> Unit,
) {
    val tiles = checkerTiles(report, pinned)
    if (tiles.isEmpty()) return
    var opened by remember(report) { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallTitle(stringResource(Res.string.checker_services_title), insideMargin = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp))
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile ->
                    ServiceTile(
                        tile = tile,
                        selected = opened == tile.id,
                        onClick = { opened = if (opened == tile.id) null else tile.id },
                        onUnpin = if (tile.unpinnable) ({ onPin(tile.id, false) }) else null,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
            row.firstOrNull { it.id == opened }?.let { tile -> ServiceDetail(tile, report.tunnel, onFindServer) }
        }
    }
}

/** A tile; a pinned site's one offers to unpin it on a long press or a right click ([onUnpin] null for the others). */
@Composable
private fun ServiceTile(tile: CheckerTile, selected: Boolean, onClick: () -> Unit, onUnpin: (() -> Unit)?, modifier: Modifier = Modifier) {
    val color = tile.status.color()
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (selected) color.copy(alpha = 0.16f) else SkipiTheme.colors.surface)
                .onSecondaryClick(enabled = onUnpin != null) { menu = true }
                .combinedClickable(onClick = onClick, onLongClick = onUnpin?.let { { menu = true } })
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatusDot(color)
            Text(
                tile.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onUnpin != null) {
            SkipiMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                sections = listOf(
                    SkipiMenuSection(
                        listOf(
                            SkipiMenuItem(
                                title = stringResource(Res.string.checker_unpin),
                                icon = SkipiMenuIcons.Unpin,
                                onClick = onUnpin,
                            ),
                        ),
                    ),
                ),
                closeOnSelection = true,
            )
        }
    }
}

@Composable
private fun ServiceDetail(tile: CheckerTile, tunnel: Boolean, onFindServer: (String?) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "${tile.title} · ${tile.status.label()}",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = tile.status.color(),
            )
            tile.service?.let { Text(it.result.describe(), fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary) }
            tile.site?.let { site -> PathResults(site, tunnel) }
            val searchable = tile.service != null || CheckAddress.parse(tile.id) is CheckAddress.Web
            if (tile.status != ServiceStatus.Available && searchable) {
                TextButton(
                    text = stringResource(Res.string.checker_find_server_for, tile.title),
                    onClick = { onFindServer(tile.id) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** What the direct path and the tunnel each saw of a site. */
@Composable
private fun PathResults(site: SiteCheck, tunnel: Boolean) {
    Text(
        "${stringResource(Res.string.checker_column_direct)}: ${site.direct.describe()}",
        fontSize = 12.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
    if (tunnel) {
        site.tunnel?.let {
            Text(
                "${stringResource(Res.string.checker_column_vpn)}: ${it.describe()}",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/** Every site, grouped, with what the direct path and the tunnel each saw. */
@Composable
private fun SiteDetails(
    report: ConnectionReport,
    initiallyExpanded: Boolean,
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val reached = report.sites.count { ReachabilityPolicy.reached(it.tunnel ?: it.direct) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CollapsibleHeader(
            title = stringResource(Res.string.checker_details),
            expanded = expanded,
            onToggle = { expanded = !expanded },
            trailing = "$reached/${report.sites.size}",
        )
        if (!expanded) return@Column
        val groups = listOf<ControlGroup?>(ControlGroup.Local, ControlGroup.Foreign, ControlGroup.Blocked, null)
        for (group in groups) {
            val sites = report.sites.filter { it.group == group }
            if (sites.isEmpty()) continue
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(
                            group.label(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.weight(1f),
                        )
                        ColumnLabel(stringResource(Res.string.checker_column_direct))
                        if (report.tunnel) ColumnLabel(stringResource(Res.string.checker_column_vpn))
                    }
                    sites.forEach { site -> SiteRow(site, report.tunnel) }
                }
            }
        }
    }
}

@Composable
private fun ControlGroup?.label(): String = stringResource(
    when (this) {
        ControlGroup.Local -> Res.string.checker_group_local
        ControlGroup.Foreign -> Res.string.checker_group_foreign
        ControlGroup.Blocked -> Res.string.checker_group_blocked
        null -> Res.string.checker_group_own
    },
)

@Composable
private fun ColumnLabel(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(ResultColumnWidth),
    )
}

/** One site: its address, and a mark per path; a failure names its stage under the address. */
@Composable
private fun SiteRow(site: SiteCheck, tunnel: Boolean) {
    var opened by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { opened = !opened }
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                site.address.removePrefix("https://").removeSuffix("/"),
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ResultMark(ReachabilityPolicy.reached(site.direct))
            if (tunnel) site.tunnel?.let { ResultMark(ReachabilityPolicy.reached(it)) }
        }
        if (opened) PathResults(site, tunnel)
    }
}

@Composable
private fun ResultMark(reached: Boolean) {
    Text(
        if (reached) "✓" else "✕",
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (reached) SkipiTheme.colors.success else SkipiTheme.colors.error,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(ResultColumnWidth),
    )
}

private val ResultColumnWidth = 72.dp

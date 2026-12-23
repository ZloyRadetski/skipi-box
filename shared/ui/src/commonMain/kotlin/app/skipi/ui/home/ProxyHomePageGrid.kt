// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import app.skipi.ui.components.pullRefreshHeaderHeightPx
import app.skipi.ui.navigation.OnNavigationReselect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.skipi.app.home.ProxyServerSummary
import app.skipi.ui.home.sections.EditableSectionHeader
import app.skipi.ui.home.sections.LocalMoveServerToSection
import app.skipi.ui.home.sections.SectionDialog
import app.skipi.ui.home.sections.SectionDialogs
import features.subscription.SubscriptionSectionEdits
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import app.skipi.app.home.ProxyHomeAction
import app.skipi.app.home.ProxyHomeActionId
import app.skipi.app.home.ProxyHomeGroupHeader
import app.skipi.app.home.ProxyHomeGroupKind
import app.skipi.app.home.ProxyHomeImportSource
import app.skipi.app.home.ProxyHomePageUiState
import app.skipi.app.home.ProxyHomeServerKind
import app.skipi.app.home.ProxyHomeServerSection
import app.skipi.ui.home.sections.SectionHeaderRow
import app.skipi.ui.home.sections.SectionListRow
import app.skipi.ui.home.sections.DroppedSections
import app.skipi.ui.home.sections.arrangedSections
import app.skipi.ui.home.sections.sectionArrangement
import app.skipi.ui.home.sections.sectionDragKeys
import app.skipi.ui.home.sections.sectionDragRows
import app.skipi.ui.home.sections.sectionListRows
import app.skipi.ui.home.sections.SectionBlock
import app.skipi.ui.home.sections.sectionBlockPart
import app.skipi.ui.home.sections.serverNeighbors
import app.skipi.ui.components.moveItem
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import features.subscription.withSectionsArranged
import app.skipi.app.home.groupHeader
import app.skipi.ui.components.longPressReorderDragHandle
import app.skipi.ui.components.rememberReorderableGridStateByKey
import app.skipi.ui.components.rememberReorderableScrollThresholdPadding
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.home_empty_search
import app.skipi.ui.resources.home_empty_servers
import app.skipi.ui.theme.SkipiTheme
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableItem

private fun LazyGridScope.proxyHomeGroupSection(
    groupSelector: (@Composable () -> Unit)?,
) {
    if (groupSelector == null) return
    item(
        key = "proxy-groups-selector",
        span = { GridItemSpan(maxLineSpan) },
        contentType = "proxy-groups-selector",
    ) {
        Box(Modifier.fillMaxWidth().padding(bottom = SkipiTheme.spacing.small)) {
            groupSelector()
        }
    }
}

@Composable
internal fun PageServerGrid(
    page: ProxyHomePageUiState,
    rowContext: ServerRowContext,
    groupHeader: ProxyHomeGroupHeader?,
    hasAnyServers: Boolean,
    availableImportSources: Set<ProxyHomeImportSource>,
    availableServerKinds: Set<ProxyHomeServerKind>,
    contentPadding: PaddingValues,
    pullRefreshController: SkipiPullToRefreshController?,
    pullRefreshPresentation: SkipiPullRefreshPresentation,
    groupSelector: (@Composable () -> Unit)?,
    scrollingHeader: (@Composable () -> Unit)?,
    onAction: (ProxyHomeAction) -> Unit,
    modifier: Modifier = Modifier,
    listsLoaded: Boolean = true,
) {
    val pageServers = page.servers
    val subscription = page.subscription
    val subscriptionGroup = page.group.kind == ProxyHomeGroupKind.Subscription
    // Manual servers, the user's proxy groups and balancers get a subscription's panel with a ping-only header.
    val panelGroup = (subscriptionGroup && subscription != null) || groupHeader != null
    val panelExpanded = page.subscriptionExpanded
    val providerSurface = SkipiTheme.colors.surface
    val providerBorder = Color.Transparent
    val providerDivider = SkipiTheme.colors.onSurface.copy(alpha = 0.08f)
    val gridState = rememberLazyGridState()
    OnNavigationReselect { gridState.animateScrollToItem(0) }
    // A subscription's sections are the user's to arrange, unless they follow the provider; other lists have none.
    val sectionsChangeable = subscriptionGroup && rowContext.canUse(ProxyHomeActionId.EditSections)
    val followingProvider = sectionsChangeable && page.group.sectionEdits.followProvider
    val sectionsEditable = sectionsChangeable && !followingProvider
    var sectionDialog by remember(page.group.id) { mutableStateOf<SectionDialog?>(null) }
    val saveSectionEdits: (SubscriptionSectionEdits) -> Unit = { edits -> onAction(ProxyHomeAction.SetSectionEdits(page.group.id, edits)) }
    // A section's place counts the servers in no section above it, so it moves only while all of them show.
    val sectionDragEnabled = sectionsEditable && rowContext.searchQuery.isBlank() && !rowContext.selecting
    // The rows that change places while a section is dragged, and a drop shown until the saved edits come back.
    var sectionDrag by remember(page.group.id) { mutableStateOf<List<String>?>(null) }
    var droppedSections by remember(page.group.id) { mutableStateOf<DroppedSections?>(null) }
    val sectionRows = page.serverSections?.let { layout ->
        val drag = sectionDrag
        val dropped = droppedSections?.takeIf { it.from === layout }
        when {
            drag != null -> sectionDragRows(drag, layout)
            dropped != null -> sectionListRows(dropped.shown)
            else -> sectionListRows(layout)
        }
    }
    // The drag handle keeps the callbacks it started with; they must still see the page as it is at the drop.
    val currentPage by rememberUpdatedState(page)
    fun startSectionDrag() {
        sectionDrag = currentPage.serverSections?.let(::sectionDragKeys)
    }
    fun dropSection() {
        val keys = sectionDrag ?: return
        sectionDrag = null
        val layout = currentPage.serverSections ?: return
        val arrangement = sectionArrangement(keys, layout)
        val saved = currentPage.group.sectionEdits
        val edits = saved.withSectionsArranged(arrangement)
        if (edits == saved) return
        droppedSections = DroppedSections(from = layout, shown = arrangedSections(layout, arrangement))
        onAction(ProxyHomeAction.SetSectionEdits(currentPage.group.id, edits))
    }
    val shownSectionOrder = page.serverSections?.sections.orEmpty().map(ProxyHomeServerSection::id)
    // While the sections follow the provider, "move to section" stays offered and explains where to change that.
    val gridRowContext = rowContext.copy(sectionsShown = sectionRows != null, sectionsEditable = sectionsChangeable)
    // Dragging is for a plain list: in sections a server can show more than once and its place follows the list.
    val reorderEnabled = sectionRows == null && proxyHomeCanReorderServers(
        sortMode = rowContext.sortMode,
        searchQuery = rowContext.searchQuery,
        visibleServerCount = pageServers.size,
    ) && rowContext.canUse(ProxyHomeActionId.ReorderServer) && !rowContext.selecting
    val reorderableState = rememberReorderableGridStateByKey(
        lazyGridState = gridState,
        hapticFeedback = LocalHapticFeedback.current,
        scrollThresholdPadding = rememberReorderableScrollThresholdPadding(
            bottom = contentPadding.calculateBottomPadding(),
        ),
    ) { fromKey, toKey ->
        sectionDrag?.let { keys ->
            val from = keys.indexOf(fromKey)
            val to = keys.indexOf(toKey)
            if (from >= 0 && to >= 0) sectionDrag = keys.moveItem(from, to)
            return@rememberReorderableGridStateByKey
        }
        if (!reorderEnabled) return@rememberReorderableGridStateByKey
        val fromServerId = pageServers.firstOrNull { server -> "server-${server.id}" == fromKey }?.id
            ?: return@rememberReorderableGridStateByKey
        val toServerId = pageServers.firstOrNull { server -> "server-${server.id}" == toKey }?.id
            ?: return@rememberReorderableGridStateByKey
        onAction(ProxyHomeAction.ReorderServer(fromServerId, toServerId))
    }
    val pullRefreshBaseHeightPx = with(LocalDensity.current) {
        (pullRefreshPresentation.circleSize + 32.dp).toPx()
    }
    val moveServerToSection: ((ProxyServerSummary) -> Unit)? = when {
        sectionsEditable -> { server -> sectionDialog = SectionDialog.MoveServer(server) }
        followingProvider -> { _ -> sectionDialog = SectionDialog.FollowingProvider }
        else -> null
    }
    Box(modifier = modifier.fillMaxSize()) {
      CompositionLocalProvider(LocalMoveServerToSection provides moveServerToSection) {
      LazyVerticalGrid(
        columns = GridCells.Fixed(1),
        state = gridState,
        modifier = Modifier.fillMaxSize()
            .then(pullRefreshController?.let { controller ->
                Modifier
                    .skipiPullToRefresh(controller)
                    .graphicsLayer {
                        translationY = pullRefreshHeaderHeightPx(controller, pullRefreshBaseHeightPx)
                    }
            } ?: Modifier),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(0.dp),
        horizontalArrangement = Arrangement.spacedBy(SkipiTheme.spacing.small),
      ) {
        if (scrollingHeader != null) {
            item(key = "scrolling-header", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                Box(Modifier.padding(bottom = SkipiTheme.spacing.small)) {
                    scrollingHeader()
                }
            }
        }
        if (panelGroup) {
            proxyHomeGroupSection(groupSelector)
            item(key = "group-header-${page.group.id}", span = { GridItemSpan(maxLineSpan) }, contentType = "subscription") {
                SkipiSubscriptionServerPanelSegment(
                    segment = if (panelExpanded) {
                        SkipiSubscriptionPanelSegment.ExpandedHeader
                    } else {
                        SkipiSubscriptionPanelSegment.CollapsedHeader
                    },
                    surfaceColor = providerSurface,
                    borderColor = providerBorder,
                    dividerColor = providerDivider,
                ) {
                    if (groupHeader != null) {
                        HomeProxyGroupCard(
                            groupId = page.group.id,
                            header = groupHeader,
                            expanded = panelExpanded,
                            onToggleExpanded = { onAction(ProxyHomeAction.ToggleSubscriptionExpanded(page.group.id)) },
                            onAction = onAction,
                        )
                    } else if (subscription != null) {
                        HomeSubscriptionCard(
                            subscription = subscription,
                            expanded = page.subscriptionExpanded,
                            onToggleExpanded = { onAction(ProxyHomeAction.ToggleSubscriptionExpanded(page.group.id)) },
                            context = gridRowContext,
                            onAction = onAction,
                        )
                    }
                }
            }
            if (panelExpanded) {
                if (pageServers.isEmpty()) {
                    item(key = "subscription-empty-${page.group.id}", span = { GridItemSpan(maxLineSpan) }, contentType = "subscription_empty") {
                        SkipiSubscriptionServerPanelSegment(
                            segment = SkipiSubscriptionPanelSegment.LastBody,
                            surfaceColor = providerSurface,
                            borderColor = providerBorder,
                            dividerColor = providerDivider,
                        ) {
                            Text(
                                text = stringResource(if (rowContext.searchQuery.isNotBlank()) Res.string.home_empty_search else Res.string.home_empty_servers),
                                color = SkipiTheme.colors.onSurfaceVariant,
                                style = SkipiTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = SkipiTheme.spacing.medium, vertical = SkipiTheme.spacing.large),
                            )
                        }
                    }
                } else if (sectionRows != null) {
                    itemsIndexed(
                        items = sectionRows,
                        key = { _, row -> row.key },
                        span = { _, _ -> GridItemSpan(maxLineSpan) },
                        contentType = { _, row -> if (row is SectionListRow.Header) "subscription_section" else "subscription_server" },
                    ) { rowIndex, row ->
                      // Headers and servers in no section are the places a dragged section can take.
                      val movable = row is SectionListRow.Header || (row is SectionListRow.Server && row.sectionId == null)
                      ReorderableItem(
                        state = reorderableState.reorderableState,
                        key = row.key,
                        enabled = sectionDragEnabled && movable,
                        animateItemModifier = Modifier,
                      ) { _ ->
                        val sectionHandle = if (sectionDragEnabled && row is SectionListRow.Header) {
                            Modifier.draggableHandle(
                                onDragStarted = {
                                    reorderableState.hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                    startSectionDrag()
                                },
                                onDragStopped = {
                                    reorderableState.hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
                                    dropSection()
                                },
                            )
                        } else {
                            null
                        }
                        SkipiSubscriptionServerPanelSegment(
                            segment = if (rowIndex == sectionRows.lastIndex) {
                                SkipiSubscriptionPanelSegment.LastBody
                            } else {
                                SkipiSubscriptionPanelSegment.Body
                            },
                            surfaceColor = providerSurface,
                            borderColor = providerBorder,
                            dividerColor = providerDivider,
                        ) {
                          SectionBlock(part = sectionBlockPart(sectionRows, rowIndex)) {
                            when (row) {
                                is SectionListRow.Header -> if (sectionsEditable) {
                                    EditableSectionHeader(
                                        section = row.section,
                                        index = shownSectionOrder.indexOf(row.section.id),
                                        count = shownSectionOrder.size,
                                        group = page.group,
                                        shownOrder = shownSectionOrder,
                                        onToggle = { onAction(ProxyHomeAction.ToggleSection(page.group.id, row.section.id)) },
                                        onOpenDialog = { sectionDialog = it },
                                        onSave = saveSectionEdits,
                                        dragHandle = sectionHandle,
                                    )
                                } else {
                                    SectionHeaderRow(
                                        section = row.section,
                                        onToggle = { onAction(ProxyHomeAction.ToggleSection(page.group.id, row.section.id)) },
                                        onLongClick = if (followingProvider) {
                                            { sectionDialog = SectionDialog.FollowingProvider }
                                        } else {
                                            null
                                        },
                                    )
                                }
                                is SectionListRow.Server -> ServerListItem(
                                    server = row.server,
                                    context = gridRowContext,
                                    serverIndex = rowIndex,
                                    totalServers = sectionRows.size,
                                    inSubscriptionGroup = true,
                                    onAction = onAction,
                                    neighbors = page.serverSections?.let { layout -> serverNeighbors(layout, row) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp),
                                )
                            }
                          }
                        }
                      }
                    }
                } else {
                    itemsIndexed(
                        items = pageServers,
                        key = { _, server -> "server-${server.id}" },
                        span = { _, _ -> GridItemSpan(maxLineSpan) },
                        contentType = { _, _ -> "subscription_server" },
                    ) { serverIndex, server ->
                        val segment = if (serverIndex == pageServers.lastIndex) {
                            SkipiSubscriptionPanelSegment.LastBody
                        } else {
                            SkipiSubscriptionPanelSegment.Body
                        }
                        ReorderableItem(
                            state = reorderableState.reorderableState,
                            key = "server-${server.id}",
                            enabled = reorderEnabled,
                            // Rows appear and disappear instantly; the default spring would animate every row.
                            animateItemModifier = Modifier,
                        ) { isDragging ->
                            val dragModifier = Modifier.longPressReorderDragHandle(
                                scope = this,
                                enabled = reorderEnabled,
                                state = reorderableState,
                            )
                            SkipiSubscriptionServerPanelSegment(
                                segment = segment,
                                surfaceColor = providerSurface,
                                borderColor = providerBorder,
                                dividerColor = providerDivider,
                            ) {
                                ServerListItem(
                                    server = server,
                                    context = gridRowContext,
                                    serverIndex = serverIndex,
                                    totalServers = pageServers.size,
                                    inSubscriptionGroup = true,
                                    isDragging = isDragging && reorderEnabled,
                                    dragModifier = dragModifier,
                                    onAction = onAction,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            if (!subscriptionGroup) {
                proxyHomeGroupSection(groupSelector)
            }
            if (pageServers.isEmpty()) {
                item(key = "empty-server-list", span = { GridItemSpan(maxLineSpan) }, contentType = "empty") {
                    Box(Modifier.padding(bottom = SkipiTheme.spacing.small)) {
                        val hasSearch = rowContext.searchQuery.isNotBlank()
                        EmptyServerListCard(
                            hasSearch = hasSearch,
                            actions = proxyHomeEmptyStateActions(
                                hasAnyServers = hasAnyServers,
                                hasSearch = hasSearch,
                                canAddSubscription = rowContext.canUse(ProxyHomeActionId.AddSubscription),
                                canImport = rowContext.canUse(ProxyHomeActionId.ImportServers),
                                importSources = availableImportSources,
                                canAddServer = rowContext.canUse(ProxyHomeActionId.AddServer) &&
                                    availableServerKinds.isNotEmpty(),
                            ),
                            canAddSubscription = rowContext.canUse(ProxyHomeActionId.AddSubscription),
                            serverKinds = availableServerKinds.takeIf {
                                rowContext.canUse(ProxyHomeActionId.AddServer)
                            }.orEmpty(),
                            onAction = onAction,
                            // Only an empty search result or a server elsewhere says anything before the lists are read.
                            reading = !listsLoaded && !hasAnyServers && !hasSearch,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = pageServers,
                    key = { _, server -> "server-${server.id}" },
                    contentType = { _, _ -> "server" },
                ) { serverIndex, server ->
                    ReorderableItem(
                        state = reorderableState.reorderableState,
                        key = "server-${server.id}",
                        enabled = reorderEnabled,
                        animateItemModifier = Modifier,
                    ) { isDragging ->
                        val dragModifier = Modifier.longPressReorderDragHandle(
                            scope = this,
                            enabled = reorderEnabled,
                            state = reorderableState,
                        )
                        ServerListItem(
                            server = server,
                            context = gridRowContext,
                            serverIndex = serverIndex,
                            totalServers = pageServers.size,
                            onAction = onAction,
                            inSubscriptionGroup = subscriptionGroup,
                            isDragging = isDragging && reorderEnabled,
                            dragModifier = dragModifier,
                            modifier = Modifier.padding(bottom = SkipiTheme.spacing.extraSmall),
                        )
                    }
                }
            }
        }
      }
      }
      SectionDialogs(
          dialog = sectionDialog,
          group = page.group,
          onOpenDialog = { sectionDialog = it },
          onSave = saveSectionEdits,
          onOpenSettings = subscription?.takeIf { rowContext.canUse(ProxyHomeActionId.EditSubscription) }
              ?.let { summary -> { onAction(ProxyHomeAction.EditSubscription(summary.id)) } },
      )
      pullRefreshController?.let { controller ->
          SkipiPullRefreshHeader(
              controller = controller,
              presentation = pullRefreshPresentation,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = contentPadding.calculateTopPadding()),
          )
      }
    }
}

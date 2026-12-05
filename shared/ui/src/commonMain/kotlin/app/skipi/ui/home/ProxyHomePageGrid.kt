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
    val reorderEnabled = proxyHomeCanReorderServers(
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
    Box(modifier = modifier.fillMaxSize()) {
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
                            context = rowContext,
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
                                    context = rowContext,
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
                            context = rowContext,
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

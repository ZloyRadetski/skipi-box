// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import app.skipi.ui.components.SkipiSearchField
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.skipi.app.home.ProxyHomeAction
import app.skipi.app.home.ProxyHomeActionId
import app.skipi.app.home.ProxyHomeConnectionMode
import app.skipi.app.home.ProxyHomeImportSource
import app.skipi.app.home.ProxyHomePageUiState
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.ProxyHomeStore
import app.skipi.app.home.ProxyHomeUiState
import app.skipi.app.home.ProxyHomeButtonPosition
import app.skipi.app.home.compactPingAction
import app.skipi.app.home.groupHeader
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_more
import app.skipi.ui.resources.home_action_add_server
import app.skipi.ui.resources.home_action_add_subscription
import app.skipi.ui.resources.home_action_refresh_subscription
import app.skipi.ui.resources.home_action_refreshing
import app.skipi.ui.resources.home_action_add_subscription
import app.skipi.ui.resources.home_search_servers
import app.skipi.ui.resources.proxy_server_list_option_sort
import app.skipi.ui.resources.proxy_server_list_update_subscriptions
import app.skipi.ui.resources.subscriptions_pull_to_refresh
import app.skipi.ui.resources.subscriptions_release_to_refresh
import app.skipi.ui.resources.subscriptions_refreshing
import app.skipi.ui.resources.subscriptions_refreshed
import app.skipi.ui.theme.SkipiTheme
import app.skipi.ui.theme.SkipiVisualProfile
import app.skipi.ui.theme.SkipiWindowClass
import kotlinx.coroutines.launch
import app.skipi.ui.navigation.SkipiNavigationAction
import app.skipi.ui.navigation.SkipiTool
import app.skipi.ui.navigation.label
import app.skipi.ui.navigation.skipiToolFromMenuId
import app.skipi.ui.navigation.skipiToolMenuId
import org.jetbrains.compose.resources.stringResource

/**
 * Unified adaptive Home screen for both Android and Desktop.
 * Adapts between compact phone layout with real horizontal pager motion and wider tablet/desktop layouts.
 * [floatingNavigationBottomInset] moves an overlaid parent navigation bar's clearance from the Home
 * viewport into list scroll space and raises the Home toolbar above that bar. Pass zero for a
 * conventional bottom bar so the supplied [contentPadding] continues to inset the viewport.
 */
@Composable
fun ProxyHomeScreen(
    store: ProxyHomeStore,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    floatingNavigationBottomInset: Dp = 0.dp,
    topContentPadding: Dp? = 40.dp,
    containerColor: Color = SkipiTheme.colors.background,
    wideSidePanel: (@Composable (Modifier) -> Unit)? = null,
    leftColumnExtra: Dp = 0.dp,
    onLeftColumnExtraChange: (Dp) -> Unit = {},
    onFloatingButtonPositionChange: (ProxyHomeButtonPosition) -> Unit = {},
    pinnedTools: List<SkipiTool> = emptyList(),
    onOpenPinnedTool: (SkipiTool) -> Unit = {},
    extraPinnedActions: List<SkipiNavigationAction> = emptyList(),
    platformBackHandler: @Composable (onBack: () -> Unit) -> Unit = {},
    listsLoaded: Boolean = true,
) {
    val state by store.uiState.collectAsState()

    ProxyHomeScreenContent(
        state = state,
        onAction = { action -> store.dispatch(action) },
        modifier = modifier,
        contentPadding = contentPadding,
        floatingNavigationBottomInset = floatingNavigationBottomInset,
        topContentPadding = topContentPadding,
        containerColor = containerColor,
        wideSidePanel = wideSidePanel,
        leftColumnExtra = leftColumnExtra,
        onLeftColumnExtraChange = onLeftColumnExtraChange,
        onFloatingButtonPositionChange = onFloatingButtonPositionChange,
        pinnedTools = pinnedTools,
        onOpenPinnedTool = onOpenPinnedTool,
        extraPinnedActions = extraPinnedActions,
        platformBackHandler = platformBackHandler,
        listsLoaded = listsLoaded,
    )
}

/**
 * [wideSidePanel] fills what the left column of a wide window has left under the server details; the Legacy
 * widget has no such column and shows it beside the server list.
 * It owns its state, so what it shows never recomposes the server list.
 */
@Composable
fun ProxyHomeScreenContent(
    state: ProxyHomeUiState,
    onAction: (ProxyHomeAction) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    floatingNavigationBottomInset: Dp = 0.dp,
    topContentPadding: Dp? = 40.dp,
    containerColor: Color = SkipiTheme.colors.background,
    wideSidePanel: (@Composable (Modifier) -> Unit)? = null,
    /** How much wider than its base the wide Home's left column starts; the host saves what [onLeftColumnExtraChange] reports. */
    leftColumnExtra: Dp = 0.dp,
    onLeftColumnExtraChange: (Dp) -> Unit = {},
    /** The user dragged the floating button elsewhere; the host saves the place. */
    onFloatingButtonPositionChange: (ProxyHomeButtonPosition) -> Unit = {},
    /** Tools shown as a menu in the header; empty hides the button. */
    pinnedTools: List<SkipiTool> = emptyList(),
    onOpenPinnedTool: (SkipiTool) -> Unit = {},
    /** Switches shown with the pinned tools in that menu: they do something instead of opening a page. */
    extraPinnedActions: List<SkipiNavigationAction> = emptyList(),
    /** Lets the host's back gesture leave selection mode. */
    platformBackHandler: @Composable (onBack: () -> Unit) -> Unit = {},
    /** False while the host is still reading its lists: an empty one then does not mean there are no servers. */
    listsLoaded: Boolean = true,
) {
val easterEgg = rememberHeaderEasterEggState()
    val windowClass = SkipiTheme.windowClass
    val isWide = proxyHomeLayoutMode(windowClass) == ProxyHomeLayoutMode.WideListAndDetails
    val isCompact = windowClass == SkipiWindowClass.Compact
    // One instance for the whole screen: a lambda capturing `state` is new on every emission and
    // would recompose every visible server row (each latency result, each tunnel status change).
    val sendState by rememberUpdatedState(state)
    val sendOnAction by rememberUpdatedState(onAction)
    val send: (ProxyHomeAction) -> Unit = remember {
        { action -> dispatchHomeIntent(sendState, action, sendOnAction) }
    }
    val scope = rememberCoroutineScope()
    val canRefreshAllSubscriptions = canUseHomeAction(
        state,
        ProxyHomeActionId.RefreshAllSubscriptions,
        allowBusy = true,
    )
    val refreshingAllSubscriptions = ProxyHomeActionId.RefreshAllSubscriptions in state.busyActions
    val pullRefreshPresentation = SkipiPullRefreshPresentation(
        pullText = stringResource(Res.string.subscriptions_pull_to_refresh),
        releaseText = stringResource(Res.string.subscriptions_release_to_refresh),
        refreshingText = stringResource(Res.string.subscriptions_refreshing),
        refreshedText = stringResource(Res.string.subscriptions_refreshed),
        color = SkipiTheme.colors.onSurfaceVariant,
    )
    val rememberedPullRefreshController = rememberSkipiPullToRefreshController(
        isRefreshing = refreshingAllSubscriptions,
        onRefresh = { send(ProxyHomeAction.RefreshAllSubscriptions) },
    )
    // Pulling the list down is a touch gesture; on Desktop a wheel or touchpad swipe up at the top
    // would only drag the list, so subscriptions refresh there through the toolbar action.
    val pullRefreshController = rememberedPullRefreshController.takeIf {
        canRefreshAllSubscriptions && SkipiTheme.visualProfile !is SkipiVisualProfile.Desktop
    }

    val maxWidth = when (windowClass) {
        SkipiWindowClass.Compact -> Modifier.fillMaxWidth()
        SkipiWindowClass.Medium,
        SkipiWindowClass.Expanded -> Modifier.widthIn(max = SkipiTheme.spacing.contentMaxWidth)
    }

    val selectedServer = state.selectedServer
    val hasTestableVisibleServers = state.servers.any { it.canTest }
    // The compact ping button measures only the selected server: its live connection while the
    // tunnel is up, otherwise the server on its own.
    val compactPing = state.compactPingAction()
    val compactPingEnabled = when (compactPing) {
        is ProxyHomeAction.TestConnection -> canUseHomeAction(state, ProxyHomeActionId.TestConnection)
        is ProxyHomeAction.TestServer -> canUseHomeAction(state, ProxyHomeActionId.TestServer)
        else -> false
    }
    // Long press on the floating ping: the whole subscription on its page, otherwise everything the page lists.
    val pagePing: ProxyHomeAction? = state.subscription
        ?.takeIf { it.serverCount > 0 && canUseHomeAction(state, ProxyHomeActionId.PingSubscription) }
        ?.let { ProxyHomeAction.PingSubscription(it.id) }
        ?: ProxyHomeAction.TestAllVisibleServers.takeIf {
            hasTestableVisibleServers && canUseHomeAction(state, ProxyHomeActionId.TestVisibleServers)
        }
    val refreshSubscriptionTitle = stringResource(Res.string.home_action_refresh_subscription)
    val refreshingSubscriptionTitle = stringResource(Res.string.home_action_refreshing)

    val addActions = proxyHomeAddMenuIds(
        canAddSubscription = canUseHomeAction(state, ProxyHomeActionId.AddSubscription),
        canImport = canUseHomeAction(state, ProxyHomeActionId.ImportServers),
        importSources = state.availableImportSources,
        canAddServer = canUseHomeAction(state, ProxyHomeActionId.AddServer) && state.availableServerKinds.isNotEmpty(),
    ).map { id ->
        when (id) {
            "add-subscription" ->
                SkipiProxyHomeHeaderAction(id, stringResource(Res.string.home_action_add_subscription), icon = homeMenuActionIcon(id))
            "add-server" -> SkipiProxyHomeHeaderAction(
                id = id,
                title = stringResource(Res.string.home_action_add_server),
                icon = homeMenuActionIcon(id),
                children = state.availableServerKinds.map { kind ->
                    SkipiProxyHomeHeaderAction("server:" + kind.name, serverKindTitle(kind), icon = homeMenuActionIcon("server:" + kind.name))
                },
            )
            else -> SkipiProxyHomeHeaderAction(
                id,
                importSourceTitle(ProxyHomeImportSource.valueOf(id.substringAfter("import:"))),
                icon = homeMenuActionIcon(id),
            )
        }
    }

    val toolActions = buildList {
        state.subscription?.let { subscription ->
            if (canUseHomeAction(state, ProxyHomeActionId.RefreshSubscription)) {
                add(SkipiProxyHomeHeaderAction(
                    id = "refresh-subscription",
                    icon = homeMenuActionIcon("refresh-subscription"),
                    title = if (subscription.refreshing) refreshingSubscriptionTitle else refreshSubscriptionTitle,
                    enabled = !subscription.refreshing && ProxyHomeActionId.RefreshSubscription !in state.busyActions,
                ))
            }
        }
        if (canUseHomeAction(state, ProxyHomeActionId.RefreshAllSubscriptions)) {
            add(SkipiProxyHomeHeaderAction(
                "refresh-all-subscriptions",
                stringResource(Res.string.proxy_server_list_update_subscriptions),
                icon = homeMenuActionIcon("refresh-all-subscriptions"),
            ))
        }
        if (canUseHomeAction(state, ProxyHomeActionId.SetSort)) {
            add(SkipiProxyHomeHeaderAction(
                id = "sort",
                icon = homeMenuActionIcon("sort"),
                title = stringResource(Res.string.proxy_server_list_option_sort),
                children = ProxyHomeSortMode.entries.map { mode ->
                    SkipiProxyHomeHeaderAction(
                        "sort:" + mode.name,
                        sortModeTitle(mode),
                        selected = state.sortMode == mode,
                        icon = homeMenuActionIcon("sort:" + mode.name),
                    )
                },
            ))
        }
        if (canUseHomeAction(state, ProxyHomeActionId.RunServerTool) && state.availableServerTools.isNotEmpty()) {
            add(SkipiProxyHomeHeaderAction(
                id = "server-tools",
                icon = homeMenuActionIcon("server-tools"),
                title = stringResource(Res.string.common_more),
                children = state.availableServerTools.map { tool ->
                    SkipiProxyHomeHeaderAction("tool:" + tool.name, serverToolTitle(tool), icon = homeMenuActionIcon("tool:" + tool.name))
                },
            ))
        }
    }

    val pinConnection = state.displayOptions.pinConnectionPanel
    val showFloatingPower = state.displayOptions.connectionMode == ProxyHomeConnectionMode.Compact ||
        state.displayOptions.classicFloatingPowerButton
    val bottomInsetTreatment = proxyHomeBottomInsetTreatment(
        contentPadding = contentPadding,
        bottomOverlayInset = floatingNavigationBottomInset,
        listReservedBottom = if (showFloatingPower) 88.dp else SkipiTheme.spacing.large,
        layoutDirection = LocalLayoutDirection.current,
    )
    val listBottomPadding = bottomInsetTreatment.listBottomPadding
    // The server list scrolls full-bleed: it grows over the column's side padding (pages keep the padding
    // as content padding) and fades at the top and bottom instead of ending in a visible edge.
    val listEdge = SkipiTheme.spacing.screenHorizontal
    val listFade = 12.dp
    val listBottomBleed = SkipiTheme.spacing.screenVertical
    val wideListFade = 24.dp
    val phoneListPadding = PaddingValues(
        start = listEdge,
        top = listFade,
        end = listEdge,
        bottom = listBottomPadding + listBottomBleed,
    )
    val phoneListModifier = Modifier
        .fillMaxSize()
        .scrollBleed(horizontal = listEdge, top = listFade, bottom = listBottomBleed)
        .verticalEdgeFade(top = listFade, bottom = listFade)

    val pageCount = state.pages.size.coerceAtLeast(1)
    val selectedPageIndex = remember(state.pages, state.selectedGroupId) {
        val idx = state.pages.indexOfFirst { it.group.id == state.selectedGroupId }
        if (idx >= 0) idx else 0
    }
    val pagerState = rememberPagerState(
        initialPage = selectedPageIndex,
        pageCount = { pageCount },
    )

    LaunchedEffect(selectedPageIndex, pageCount) {
        if (selectedPageIndex in 0 until pageCount && pagerState.currentPage != selectedPageIndex && !pagerState.isScrollInProgress) {
            pagerState.scrollToPage(selectedPageIndex)
        }
    }

    val latestState by rememberUpdatedState(state)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage to pagerState.layoutInfo.viewportSize.width }
            .collect { (settledIndex, viewportWidth) ->
                val current = latestState
                pagerSettledGroupToSelect(
                    groupIds = current.pages.map { it.group.id },
                    settledIndex = settledIndex,
                    viewportWidth = viewportWidth,
                    selectedGroupId = current.selectedGroupId,
                )?.let { groupId -> send(ProxyHomeAction.SelectGroup(groupId)) }
            }
    }

    // While the user swipes, the title follows the page that is more than half in view. The heavy part, selecting the
    // group and recomputing the screen, still waits for the swipe to settle.
    var swipeGroupId by remember { mutableStateOf<String?>(null) }
    val programmaticScroll = remember { BooleanArray(1) }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .collect { page ->
                if (!programmaticScroll[0]) {
                    val pageGroupId = latestState.pages.getOrNull(page)?.group?.id
                    swipeGroupId = pageGroupId?.takeIf { it != latestState.selectedGroupId }
                }
            }
    }
    LaunchedEffect(state.selectedGroupId) { swipeGroupId = null }

    val onSelectGroupTab: (String) -> Unit = { groupId ->
        val targetIndex = latestState.pages.indexOfFirst { it.group.id == groupId }
        if (targetIndex >= 0 && targetIndex != pagerState.currentPage) {
            scope.launch {
                programmaticScroll[0] = true
                swipeGroupId = null
                try {
                    // A far target would compose every page in between; jump to it instead of animating past them.
                    if (kotlin.math.abs(targetIndex - pagerState.currentPage) > 1) {
                        pagerState.scrollToPage(targetIndex)
                    } else {
                        pagerState.animateScrollToPage(targetIndex)
                    }
                } finally {
                    programmaticScroll[0] = false
                }
            }
        }
        if (groupId != latestState.selectedGroupId) {
            send(ProxyHomeAction.SelectGroup(groupId))
        }
    }
    // The server grid takes only what it shows, so the rest of the state (traffic, tunnel) is not its input.
    val rowContext = remember(
        state.sortMode,
        state.searchQuery,
        state.availableActions,
        state.busyActions,
        state.availableCopyFormats,
        state.displayOptions,
        state.markedServerIds,
    ) { state.toServerRowContext() }
    val hasAnyServers = remember(state.pages, state.servers) {
        state.pages.any { it.servers.isNotEmpty() } || state.servers.isNotEmpty()
    }
    val groupSelectorContent: (@Composable () -> Unit)? = if (state.groups.size > 1) {
        {
            HomeGroupSelector(
                groups = state.groups,
                selectedGroupId = state.selectedGroupId,
                availableActions = state.availableActions,
                busyActions = state.busyActions,
                isTestingLatency = state.isTestingLatency,
                onAction = send,
                displayedGroupId = swipeGroupId,
                onSelectGroup = onSelectGroupTab,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(containerColor)
            .padding(bottomInsetTreatment.viewportPadding),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(maxWidth)
                .padding(horizontal = SkipiTheme.spacing.screenHorizontal)
                .padding(top = topContentPadding ?: 40.dp)
                .padding(bottom = SkipiTheme.spacing.screenVertical),
        ) {
            SkipiProxyHomeHeader(
                state = SkipiProxyHomeHeaderState(title = "SKIPI"),
                colors = SkipiProxyHomeHeaderColors(
                    text = SkipiTheme.colors.onBackground,
                    mutedText = SkipiTheme.colors.onSurfaceVariant,
                    accent = SkipiTheme.colors.accent,
                ),
                addActions = addActions,
                toolActions = toolActions,
                pinnedToolActions = pinnedTools.map { tool ->
                    SkipiProxyHomeHeaderAction(id = skipiToolMenuId(tool), title = tool.label(), icon = tool.icon)
                } + extraPinnedActions.mapIndexed { index, action ->
                    SkipiProxyHomeHeaderAction(id = ExtraPinnedActionIdPrefix + index, title = action.label, icon = action.icon)
                },
                onPinnedToolAction = { id ->
                    if (id.startsWith(ExtraPinnedActionIdPrefix)) {
                        extraPinnedActions.getOrNull(id.removePrefix(ExtraPinnedActionIdPrefix).toIntOrNull() ?: -1)?.onClick?.invoke()
                    } else {
                        skipiToolFromMenuId(id)?.let(onOpenPinnedTool)
                    }
                },
                easterEgg = easterEgg,
                onAddAction = { id ->
                    when {
                        id == "add-subscription" -> send(ProxyHomeAction.AddSubscription)
                        id.startsWith("server:") -> state.availableServerKinds
                            .firstOrNull { it.name == id.substringAfter("server:") }
                            ?.let { kind -> send(ProxyHomeAction.AddServer(kind)) }
                        id.startsWith("import:") -> state.availableImportSources
                            .firstOrNull { it.name == id.substringAfter("import:") }
                            ?.let { source -> send(ProxyHomeAction.ImportServers(source)) }
                    }
                },
                onToolAction = { id ->
                    when {
                        id == "refresh-subscription" -> state.subscription?.let { send(ProxyHomeAction.RefreshSubscription(it.id)) }
                        id == "refresh-all-subscriptions" -> send(ProxyHomeAction.RefreshAllSubscriptions)
                            id.startsWith("sort:") -> ProxyHomeSortMode.entries
                            .firstOrNull { it.name == id.substringAfter("sort:") }
                            ?.let { mode -> send(ProxyHomeAction.SetSort(mode)) }
                        id.startsWith("tool:") -> state.availableServerTools
                            .firstOrNull { it.name == id.substringAfter("tool:") }
                            ?.let { tool -> send(ProxyHomeAction.RunServerTool(tool)) }
                    }
                },
            )

            Spacer(Modifier.height(SkipiTheme.spacing.small))

            if (state.markedServerIds.isNotEmpty()) {
                platformBackHandler { send(ProxyHomeAction.ClearServerMarks) }
                HomeServerSelectionBar(state = state, onAction = send)
                Spacer(Modifier.height(SkipiTheme.spacing.small))
            }

            if (isWide) {
                val wideList: @Composable (Modifier) -> Unit = { listModifier ->
                    val wideSelectedPage = state.pages.firstOrNull { it.group.id == state.selectedGroupId }
                        ?: state.pages.firstOrNull()
                        ?: ProxyHomePageUiState(
                            group = state.groups.firstOrNull() ?: app.skipi.app.home.ProxyGroupSummary(
                                id = "default",
                                title = "",
                                serverCount = state.servers.size,
                                enabled = true,
                            ),
                            servers = state.servers,
                            subscription = state.subscription,
                            subscriptionExpanded = true,
                        )
                    // The list runs on to the window's lower edge and fades out at both ends instead of ending in a cut.
                    Box(
                        modifier = listModifier
                            .fillMaxSize()
                            .scrollBleed(horizontal = 0.dp, top = wideListFade, bottom = listBottomBleed)
                            .verticalEdgeFade(top = wideListFade, bottom = wideListFade),
                    ) {
                        PageServerGrid(
                            page = wideSelectedPage,
                            rowContext = rowContext,
                            groupHeader = state.groupHeader(wideSelectedPage),
                            hasAnyServers = hasAnyServers,
                            listsLoaded = listsLoaded,
                            availableImportSources = state.availableImportSources,
                            availableServerKinds = state.availableServerKinds,
                            contentPadding = PaddingValues(top = wideListFade, bottom = listBottomPadding + listBottomBleed),
                            pullRefreshController = pullRefreshController,
                            pullRefreshPresentation = pullRefreshPresentation,
                            groupSelector = groupSelectorContent,
                            scrollingHeader = if (state.searchEnabled && state.isSearchVisible) {
                                {
                                    SkipiSearchField(
                                        value = state.searchQuery,
                                        onValueChange = { query -> send(ProxyHomeAction.SetSearchQuery(query)) },
                                        placeholder = stringResource(Res.string.home_search_servers),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            } else {
                                null
                            },
                            onAction = send,
                        )
                    }
                }
                if (state.displayOptions.connectionMode == ProxyHomeConnectionMode.Legacy) {
                    // The widget from before the redesign keeps its layout: the card on top, a pane beside the list.
                    // Desktop puts the side panel into that pane (no pane without one); elsewhere it shows details.
                    val isDesktop = SkipiTheme.visualProfile is SkipiVisualProfile.Desktop
                    HomeConnectionPanel(
                        state = state,
                        compact = false,
                        onToggle = { send(ProxyHomeAction.ToggleTunnel) },
                    )
                    Spacer(Modifier.height(SkipiTheme.spacing.medium))
                    Row(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(SkipiTheme.spacing.medium),
                    ) {
                        wideList(Modifier.weight(1.1f))
                        val paneModifier = Modifier.weight(0.9f).fillMaxSize()
                        if (isDesktop) {
                            wideSidePanel?.invoke(paneModifier)
                        } else {
                            LegacyServerDetailsPane(
                                state = state,
                                server = selectedServer,
                                onTest = { s -> send(ProxyHomeAction.TestServer(s.id)) },
                                modifier = paneModifier,
                            )
                        }
                    }
                } else {
                    // The left column starts as wide as the button needs; dragging the divider widens it.
                    // Read only while measuring, so a drag relayouts the row and never recomposes the screen.
                    val leftColumnExtraState = remember(leftColumnExtra) { mutableStateOf(leftColumnExtra) }
                    val latestOnLeftColumnExtraChange by rememberUpdatedState(onLeftColumnExtraChange)
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    val leftColumnBase = maxOf(300.dp, skipiClassicButtonOuterSize(state.displayOptions.classicButtonSize, compact = false))
                    val leftColumnMax = maxOf(leftColumnBase, this@BoxWithConstraints.maxWidth * 0.6f)
                    Row(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .layout { measurable, constraints ->
                                    val width = (leftColumnBase + leftColumnExtraState.value)
                                        .coerceIn(leftColumnBase, leftColumnMax)
                                        .roundToPx()
                                    val placeable = measurable.measure(
                                        constraints.copy(minWidth = width, maxWidth = width),
                                    )
                                    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
                                },
                        ) {
                            val leftColumnScroll = rememberScrollState()
                            val auraBleed = skipiClassicButtonAuraBleed(state.displayOptions.classicButtonSize, compact = false)
                            Column(
                                modifier = Modifier
                                    .scrollBleed(horizontal = auraBleed, top = auraBleed)
                                    // The aura may reach over the header while it rests; scrolled content may not.
                                    .drawWithContent {
                                        clipRect(top = minOf(auraBleed.toPx(), leftColumnScroll.value.toFloat())) {
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                                    .verticalScroll(leftColumnScroll)
                                    .padding(start = auraBleed, top = auraBleed, end = auraBleed),
                            ) {
                                HomeConnectionPanel(
                                    state = state,
                                    compact = false,
                                    onToggle = { send(ProxyHomeAction.ToggleTunnel) },
                                )
                                Spacer(Modifier.height(SkipiTheme.spacing.medium))
                                SelectedServerDetailsPane(
                                    state = state,
                                    server = selectedServer,
                                    onTest = { s -> send(ProxyHomeAction.TestServer(s.id)) },
                                )
                            }
                            wideSidePanel?.let { panel ->
                                Spacer(Modifier.height(SkipiTheme.spacing.medium))
                                panel(Modifier.fillMaxWidth().weight(1f))
                            }
                        }
                        SkipiPaneDivider(
                            onDrag = { delta ->
                                leftColumnExtraState.value = (leftColumnExtraState.value + delta)
                                    .coerceIn(0.dp, leftColumnMax - leftColumnBase)
                            },
                            onDragStopped = { latestOnLeftColumnExtraChange(leftColumnExtraState.value) },
                            width = SkipiTheme.spacing.large,
                        )
                        wideList(Modifier.weight(1f))
                    }
                    }
                }
            } else {
                if (pinConnection) {
                    val showPinnedSearch = state.searchEnabled && state.isSearchVisible
                    HomeConnectionPanel(
                        state = state,
                        compact = isCompact,
                        onToggle = { send(ProxyHomeAction.ToggleTunnel) },
                        modifier = Modifier.fillMaxWidth().padding(
                            bottom = if (showPinnedSearch) {
                                SkipiTheme.spacing.small
                            } else {
                                0.dp
                            },
                        ),
                        showCardPowerControl = !showFloatingPower,
                    )
                    AnimatedVisibility(
                        visible = showPinnedSearch,
                        enter = fadeIn() + expandVertically(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        SkipiSearchField(
                            value = state.searchQuery,
                            onValueChange = { query -> send(ProxyHomeAction.SetSearchQuery(query)) },
                            placeholder = stringResource(Res.string.home_search_servers),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(SkipiTheme.spacing.small))
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    if (state.pages.isEmpty()) {
                        val fallbackPage = ProxyHomePageUiState(
                            group = state.groups.firstOrNull() ?: app.skipi.app.home.ProxyGroupSummary(
                                id = "default",
                                title = "",
                                serverCount = state.servers.size,
                                enabled = true,
                            ),
                            servers = state.servers,
                            subscription = state.subscription,
                            subscriptionExpanded = true,
                        )
                        PageServerGrid(
                            page = fallbackPage,
                            rowContext = rowContext,
                            groupHeader = state.groupHeader(fallbackPage),
                            hasAnyServers = hasAnyServers,
                            listsLoaded = listsLoaded,
                            availableImportSources = state.availableImportSources,
                            availableServerKinds = state.availableServerKinds,
                            modifier = phoneListModifier,
                            contentPadding = phoneListPadding,
                            pullRefreshController = pullRefreshController,
                            pullRefreshPresentation = pullRefreshPresentation,
                            groupSelector = groupSelectorContent,
                            scrollingHeader = if (pinConnection) null else {
                                {
                                    ScrollingConnectionHeader(state, isCompact, showFloatingPower, send)
                                }
                            },
                            onAction = send,
                        )
                    } else {
                        HorizontalPager(
                            state = pagerState,
                            modifier = phoneListModifier,
                            userScrollEnabled = state.subscriptionSwipeEnabled && state.markedServerIds.isEmpty(),
                            verticalAlignment = Alignment.Top,
                            pageSpacing = SkipiTheme.spacing.medium,
                            beyondViewportPageCount = 0,
                        ) { pageIndex ->
                            val page = state.pages.getOrNull(pageIndex) ?: state.pages[0]
                            PageServerGrid(
                                page = page,
                                rowContext = rowContext,
                                groupHeader = state.groupHeader(page),
                                hasAnyServers = hasAnyServers,
                                listsLoaded = listsLoaded,
                                availableImportSources = state.availableImportSources,
                                availableServerKinds = state.availableServerKinds,
                                contentPadding = phoneListPadding,
                                pullRefreshController = pullRefreshController,
                                pullRefreshPresentation = pullRefreshPresentation,
                                groupSelector = groupSelectorContent,
                                scrollingHeader = if (pinConnection) null else {
                                    {
                                        ScrollingConnectionHeader(state, isCompact, showFloatingPower, send)
                                    }
                                },
                                onAction = send,
                            )
                        }
                    }
                }
            }
        }
        // The wide layout has no floating button. The dock spans the screen so the button can rest anywhere on it.
        if (!isWide && state.markedServerIds.isEmpty()) {
            FloatingToolbarDock(
                position = state.displayOptions.floatingButtonPosition,
                onPositionChange = onFloatingButtonPositionChange,
                modifier = Modifier
                    .matchParentSize()
                    .padding(
                        horizontal = SkipiTheme.spacing.screenHorizontal + 20.dp,
                        vertical = SkipiTheme.spacing.screenVertical + 20.dp,
                    )
                    .padding(bottom = bottomInsetTreatment.floatingToolbarBottomPadding),
            ) { gripModifier ->
                SkipiProxyHomeFloatingToolbar(
                    running = state.isRunning,
                    isConnecting = state.isConnecting,
                    isTestingLatency = state.isTestingLatency,
                    canToggleTunnel = state.canToggleTunnel && canUseHomeAction(state, ProxyHomeActionId.ToggleTunnel, allowBusy = true),
                    canTestLatency = if (state.isTestingLatency) {
                        canUseHomeAction(state, ProxyHomeActionId.CancelLatencyTests, allowBusy = true)
                    } else {
                        compactPingEnabled
                    },
                    showToggleAction = showFloatingPower,
                    showPingAction = showFloatingPower,
                    onToggleRunning = { send(ProxyHomeAction.ToggleTunnel) },
                    onTestLatency = {
                        if (state.isTestingLatency) send(ProxyHomeAction.CancelLatencyTests)
                        else compactPing?.let(send)
                    },
                    onTestAllLatency = pagePing?.let { action -> { send(action) } },
                    dragGripModifier = gripModifier,
                )
            }
        }
        HeaderEasterEggOverlay(easterEgg)
    }
}

/** The connection panel and search field that scroll with the server list when the panel is not pinned. */
@Composable
private fun ScrollingConnectionHeader(
    state: ProxyHomeUiState,
    isCompact: Boolean,
    showFloatingPower: Boolean,
    send: (ProxyHomeAction) -> Unit,
) {
    val showSearch = state.searchEnabled && state.isSearchVisible
    Column {
        HomeConnectionPanel(
            state = state,
            compact = isCompact,
            onToggle = { send(ProxyHomeAction.ToggleTunnel) },
            modifier = Modifier.fillMaxWidth().padding(
                bottom = if (showSearch) {
                    SkipiTheme.spacing.small
                } else {
                    0.dp
                },
            ),
            showCardPowerControl = !showFloatingPower,
        )
        AnimatedVisibility(
            visible = showSearch,
            enter = fadeIn() + expandVertically(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            SkipiSearchField(
                value = state.searchQuery,
                onValueChange = { query -> send(ProxyHomeAction.SetSearchQuery(query)) },
                placeholder = stringResource(Res.string.home_search_servers),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * The group a settled pager page should select, or null when the pager must not override the selection:
 * a collapsed (e.g. minimized window) viewport, an unknown page, or a page that is already selected.
 */
internal fun pagerSettledGroupToSelect(
    groupIds: List<String>,
    settledIndex: Int,
    viewportWidth: Int,
    selectedGroupId: String?,
): String? {
    if (viewportWidth <= 0) return null
    val groupId = groupIds.getOrNull(settledIndex) ?: return null
    return groupId.takeIf { it != selectedGroupId }
}

private const val ExtraPinnedActionIdPrefix = "pinned-action:"

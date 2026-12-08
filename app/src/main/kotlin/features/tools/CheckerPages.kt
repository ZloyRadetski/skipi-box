// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools

import app.navigation.PageBackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.LocalAppServices
import app.LocalAppStateStore
import app.LocalIsWideScreen
import app.LocalNavigator
import app.LocalUpdateAppState
import app.collectProxyServerListState
import app.navigation.Route
import app.skipi.app.store.SharedApplicationAction
import app.skipi.ui.diagnostics.checker.SkipiCheckerListsScreen
import app.skipi.ui.diagnostics.checker.SkipiCheckerScreen
import app.skipi.ui.diagnostics.checker.SkipiCheckerSearchScreen
import app.skipi.ui.diagnostics.checker.checkerServerScopes
import app.skipi.ui.diagnostics.checker.searchChoices
import app.R
import features.proxy.server.list.AllProxyGroupId
import features.proxy.server.list.ProxyHomeCatalog
import features.proxy.server.list.proxyServerListGroups
import features.proxy.server.list.toProxyHomeCatalog
import features.proxy.server.usecase.restartProxyServiceAfterSelection
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/** The servers and groups the home screen shows, for naming servers and choosing where to search. */
@Composable
private fun rememberCheckerCatalog(): ProxyHomeCatalog {
    val stateStore = LocalAppStateStore.current
    val listState by stateStore.collectProxyServerListState()
    val appState by stateStore.state.collectAsState()
    val allGroupName = stringResource(R.string.proxy_server_list_all)
    val defaultGroupName = stringResource(R.string.subscription_default_group)
    val autoBalancerGroupName = stringResource(R.string.proxy_server_list_auto_balancers)
    return remember(listState, appState.selectedProxyServerId, allGroupName) {
        appState.toProxyHomeCatalog(
            groupState = proxyServerListGroups(
                state = listState,
                selectedGroupId = AllProxyGroupId,
                searchValue = "",
                allGroupName = allGroupName,
                defaultGroupName = defaultGroupName,
                autoBalancerGroupName = autoBalancerGroupName,
            ),
        )
    }
}

/** The checker of the current connection. */
@Composable
fun CheckerPage(padding: PaddingValues) {
    val model = AndroidChecker.model(LocalContext.current)
    val state by model.check.state.collectAsState()
    val settings by model.settings.collectAsState()
    val appState by LocalAppStateStore.current.state.collectAsState()
    val catalog = rememberCheckerCatalog()
    val navigator = LocalNavigator.current
    val current = catalog.servers.firstOrNull { it.selected }
    SkipiCheckerScreen(
        state = state,
        country = settings.country,
        currentServer = if (appState.proxyRunning) current?.let { listOfNotNull(it.flag, it.title).joinToString(" ") } else null,
        directIsConnectOnly = false,
        padding = padding,
        isWideScreen = LocalIsWideScreen.current,
        onBack = {
            model.check.stop()
            navigator.pop()
        },
        onCheck = model::startCheck,
        onStop = model.check::stop,
        onCountry = { country -> model.updateSettings { it.copy(country = country) } },
        onFindServer = { serviceId -> navigator.push(Route.CheckerSearch(serviceId = serviceId)) },
        onEditLists = { navigator.push(Route.CheckerLists) },
        pinned = settings.pinned,
        onPin = { site, pinned -> model.updateSettings { it.withPinned(site, pinned) } },
        unpinnedServices = settings.unpinnedServices,
        onPinService = { id, pinned -> model.updateSettings { it.withServicePinned(id, pinned) } },
    )
}

/** The search for servers a service works through. */
@Composable
fun CheckerSearchPage(padding: PaddingValues, route: Route.CheckerSearch) {
    val model = AndroidChecker.model(LocalContext.current)
    val state by model.search.state.collectAsState()
    val settings by model.settings.collectAsState()
    val lists by model.lists.collectAsState()
    val catalog = rememberCheckerCatalog()
    val navigator = LocalNavigator.current
    val services = LocalAppServices.current
    val stateStore = LocalAppStateStore.current
    val updateAppState = LocalUpdateAppState.current
    LaunchedEffect(Unit) { if (model.lists.value == null) model.loadLists() }
    val marked = route.serverIds.mapTo(hashSetOf(), Int::toString)
    SkipiCheckerSearchScreen(
        state = state,
        choices = searchChoices(lists?.services.orEmpty(), settings.custom, settings::isEnabled, settings.pinned, lists?.country?.let(settings::edit)),
        initialChoice = route.serviceId?.let(::setOf) ?: settings.searchServices,
        scopes = checkerServerScopes(catalog.groups, catalog.servers, marked, picked = settings.searchServers),
        initialScope = if (marked.isEmpty()) settings.searchScope else null,
        servers = catalog.servers,
        padding = padding,
        isWideScreen = LocalIsWideScreen.current,
        onBack = { navigator.pop() },
        onSearch = { serverIds, choiceIds ->
            model.startSearch(serverIds, choiceIds)
        },
        onStop = model.search::stop,
        onNewSearch = model.search::clear,
        onAddAddress = { input -> settings.withSearchAddress(input) != null && run { model.updateSettings { it.withSearchAddress(input) ?: it }; true } },
        onRemoveAddress = { key -> model.updateSettings { it.withoutCustom(key) } },
        onChoiceChange = { ids -> model.updateSettings { it.copy(searchServices = ids) } },
        onPickedServers = { ids -> model.updateSettings { it.copy(searchServers = ids) } },
        onScopeChange = { id -> model.updateSettings { it.copy(searchScope = id) } },
        platformBackHandler = { back -> PageBackHandler(back) },
        onConnect = { serverId ->
            services.appScope.launch {
                val previous = stateStore.currentState.selectedProxyServerId
                services.sharedApplicationStore.dispatchAndAwait(SharedApplicationAction.SelectProxyServer(serverId))
                // A running tunnel moves to the server at once, as when it is picked in the list.
                restartProxyServiceAfterSelection(
                    previousServerId = previous,
                    serverId = serverId,
                    scope = services.appScope,
                    serviceRestartMutex = Mutex(),
                    stateStore = stateStore,
                    proxyEngine = services.proxyEngine,
                    updateAppState = updateAppState,
                )
            }
            navigator.pop()
        },
    )
}

/** What the checker looks at. */
@Composable
fun CheckerListsPage(padding: PaddingValues) {
    val model = AndroidChecker.model(LocalContext.current)
    val settings by model.settings.collectAsState()
    val lists by model.lists.collectAsState()
    val listUpdate by model.listUpdate.collectAsState()
    val navigator = LocalNavigator.current
    LaunchedEffect(Unit) { model.loadLists() }
    SkipiCheckerListsScreen(
        settings = settings,
        lists = lists,
        listUpdate = listUpdate,
        padding = padding,
        isWideScreen = LocalIsWideScreen.current,
        onBack = { navigator.pop() },
        onSettings = model::updateSettings,
        onUpdateLists = model::updateLists,
    )
}

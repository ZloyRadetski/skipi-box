// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import app.AppState
import engine.proxy.LocalProxyRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.skipi.app.home.ProxyHomeTunnelIp
import app.skipi.app.home.lookupHostAddress
import app.skipi.app.home.resolveTunnelIpWithServerFallback
import features.proxy.server.model.connectionEndpointOrNull
import features.tools.AndroidDiagnostics
import platform.TunnelFailure
import platform.TunnelPhase
import platform.TunnelSnapshot
import features.settings.currentTunnelMemoryPssKb
import features.settings.formatTunnelMemory
import utils.runCatchingCancellable
import android.content.Context
import androidx.compose.runtime.State
import app.ProxyServerListState
import platform.TunnelController

/** The tunnel state of Home, measured again while a service operation is in progress. */
@Composable
internal fun rememberHomeTunnelSnapshot(
    tunnelController: TunnelController,
    proxyRunning: Boolean,
    serviceOperationState: State<Boolean>,
): TunnelSnapshot {
    val serviceOperationInProgress by serviceOperationState
    var measuredTunnelSnapshot by remember { mutableStateOf(TunnelSnapshot()) }
    LaunchedEffect(tunnelController, proxyRunning, serviceOperationInProgress) {
        do {
            measuredTunnelSnapshot = runCatchingCancellable { tunnelController.snapshot() }
                .getOrElse { failure ->
                    TunnelSnapshot(
                        phase = TunnelPhase.Failed,
                        failure = TunnelFailure(
                            code = "android_tunnel_snapshot_failed",
                            message = failure.message ?: "Could not read Android VPN state.",
                            recoverable = true,
                        ),
                    )
                }
            if (!serviceOperationInProgress) break
            kotlinx.coroutines.delay(250)
        } while (true)
    }
    return measuredTunnelSnapshot
}

/** The tunnel memory shown on Home, or null while the tile is off or has nothing to show. */
@Composable
internal fun rememberHomeRuntimeOutboundMetric(
    context: Context,
    proxyRunning: Boolean,
    proxyListStateHolder: State<ProxyServerListState>,
): String? {
    val proxyListState by proxyListStateHolder
    val memoryLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val tunnelMemoryKb by produceState(
        initialValue = 0L,
        context,
        proxyRunning,
        proxyListState.showTunnelMemoryOnHome,
        memoryLifecycleOwner,
    ) {
        // The key changes with both flags, so a disabled counter needs no polling loop at all.
        if (!proxyRunning || !proxyListState.showTunnelMemoryOnHome) {
            value = 0L
            return@produceState
        }
        // Poll only while the app is visible: a backgrounded screen must not wake the CPU every 3 s.
        memoryLifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                // Reflection, JSON and a binder call: keep them off the UI thread.
                value = kotlinx.coroutines.withContext(Dispatchers.IO) { context.currentTunnelMemoryPssKb() }
                kotlinx.coroutines.delay(3_000)
            }
        }
    }
    val runtimeOutboundMetric = if (
        proxyRunning && proxyListState.showTunnelMemoryOnHome && tunnelMemoryKb > 0L
    ) {
        formatTunnelMemory(tunnelMemoryKb)
    } else {
        null
    }
    return runtimeOutboundMetric
}

/** The address the Home tile shows for the running tunnel. */
@Composable
internal fun rememberHomeTunnelIp(
    context: Context,
    proxyRunning: Boolean,
    proxyListStateHolder: State<ProxyServerListState>,
    appStateHolder: State<AppState>,
): ProxyHomeTunnelIp? {
    val proxyListState by proxyListStateHolder
    val appState by appStateHolder
    // The address is re-resolved whenever the tunnel (re)starts or another server becomes active, and
    // not at all while the tile is switched off. The app state stays "running" while a server switch restarts
    // the tunnel, so the restart itself is seen through the session.
    val tunnelSession by LocalProxyRuntime.session.collectAsState()
    val tunnelIp by produceState<ProxyHomeTunnelIp?>(
        initialValue = null,
        context,
        proxyRunning,
        proxyListState.showTunnelIpOnHome,
        appState.selectedProxyServerId,
        tunnelSession,
    ) {
        value = null
        if (!proxyRunning || !proxyListState.showTunnelIpOnHome) return@produceState
        // The tile shows the config's server address (a domain resolved) until the public one is known.
        val serverHost = appState.proxyServers.firstOrNull { it.id == appState.selectedProxyServerId }
            ?.server?.connectionEndpointOrNull()?.host
        resolveTunnelIpWithServerFallback(
            serverHost = serverHost,
            lookupHost = ::lookupHostAddress,
            publish = { value = it },
            fetch = {
                LocalProxyRuntime.awaitRunning()
                AndroidDiagnostics.fetchIpInfo(context)
            },
        )
    }
    return tunnelIp
}

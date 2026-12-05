// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools

import android.content.Context
import app.AppState
import app.SkipiApplication
import app.skipi.app.home.resolveProxyHomeLatencyUrl
import app.skipi.app.tools.DiagnosticsRoute
import app.skipi.app.tools.JvmDiagnosticsHttpClient
import app.skipi.app.tools.checker.CheckerListRepository
import app.skipi.app.tools.checker.CheckerModel
import app.skipi.app.tools.checker.FileCheckerListStore
import app.skipi.app.tools.checker.ServerUrlProbe
import app.skipi.app.tools.checker.directCountryCode
import app.skipi.ui.resources.Res
import engine.proxy.latency.AndroidProxyLatencyTester
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/**
 * Android host of the site checker. One model for the app, so a check or a search keeps running and its result
 * stays when the screen is left.
 */
internal object AndroidChecker {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var instance: CheckerModel? = null

    fun model(context: Context): CheckerModel = instance ?: synchronized(this) {
        instance ?: create(context.applicationContext).also { instance = it }
    }

    private fun create(context: Context): CheckerModel {
        val stateStore = (context as SkipiApplication).stateStore
        val tester = AndroidProxyLatencyTester(context)
        val store = FileCheckerListStore(File(context.filesDir, "checker"))
        // The resource paths a real-connection probe needs are prepared once per state, not once per probe.
        var probeEnvironment: Pair<AppState, AndroidProxyLatencyTester.ProbeEnvironment>? = null
        fun environmentFor(state: AppState) = synchronized(this) {
            probeEnvironment?.takeIf { it.first === state }?.second
                ?: tester.ProbeEnvironment(state).also { probeEnvironment = state to it }
        }
        return CheckerModel(
            scope = scope,
            repository = CheckerListRepository(
                bundled = { name -> Res.readBytes("files/checker/$name").decodeToString() },
                store = store,
                http = AndroidDiagnostics.httpClient(context),
            ),
            store = store,
            environment = { AndroidDiagnostics.checkerEnvironment(context) },
            serverProbe = ServerUrlProbe { serverId, url ->
                val state = stateStore.currentState
                val server = state.proxyServers.firstOrNull { it.id == serverId } ?: return@ServerUrlProbe null
                tester.measureUrl(state, server, url, environmentFor(state))
            },
            connectivityUrl = { resolveProxyHomeLatencyUrl(stateStore.currentState.subscriptionPingUrl) },
            // The app is outside its own tunnel, so this is the address of the network itself.
            detectCountry = { directCountryCode(JvmDiagnosticsHttpClient(DiagnosticsRoute.Direct)) },
        )
    }
}

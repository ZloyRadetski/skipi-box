// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.home.ProxyGroupSummary
import app.skipi.app.home.ProxyServerSummary
import app.skipi.app.tools.DiagnosticsRoute
import app.skipi.app.tools.JvmDiagnosticsHttpClient
import app.skipi.app.tools.checker.CheckerEnvironment
import app.skipi.app.tools.checker.CheckerListRepository
import app.skipi.app.tools.checker.CheckerModel
import app.skipi.app.tools.checker.ConnectOnlyProbe
import app.skipi.app.tools.checker.FileCheckerListStore
import app.skipi.app.tools.checker.JvmProbeRoute
import app.skipi.app.tools.checker.JvmReachabilityProbe
import app.skipi.app.tools.checker.ProbePath
import app.skipi.app.tools.checker.ReachabilityProbe
import app.skipi.app.tools.checker.ServerUrlProbe
import app.skipi.app.tools.checker.directCountryCode
import app.skipi.ui.resources.Res
import platform.LocalProxyXrayConfigOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import java.io.File

/** The servers and groups the home screen shows, for naming servers and choosing where the checker searches. */
internal data class DesktopCheckerCatalog(
    val groups: List<ProxyGroupSummary> = emptyList(),
    val servers: List<ProxyServerSummary> = emptyList(),
)

/** What the checker pages of the settings need from the application. */
internal class DesktopCheckerHost(
    val model: CheckerModel,
    val catalog: () -> DesktopCheckerCatalog,
    /** The tunnel runs in TUN mode: the direct path can only be checked by connecting. */
    val directIsConnectOnly: () -> Boolean,
    val tunnelRunning: () -> Boolean,
    val onConnect: (serverId: Int) -> Unit,
)

/**
 * Desktop host of the site checker. Without TUN the app's own sockets go straight to the network, so the direct path
 * is a full check; in TUN mode they would enter the tunnel, and only Core dials around it, so the direct path is a TCP
 * connect made by Core. The tunnel path is the running session's local proxy, as for the other tools.
 */
internal class DesktopChecker(
    private val activeOptions: () -> LocalProxyXrayConfigOptions?,
    private val tunMode: () -> Boolean,
    private val coreConnect: (host: String, port: Int, timeoutMillis: Int) -> Result<Long>,
    serverProbe: ServerUrlProbe,
    connectivityUrl: () -> String,
    directory: File,
) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun directIsConnectOnly(): Boolean = tunMode() && activeOptions() != null

    private val store = FileCheckerListStore(directory)

    val model = CheckerModel(
        scope = scope,
        repository = CheckerListRepository(
            bundled = { name -> Res.readBytes("files/checker/$name").decodeToString() },
            store = store,
            http = { url, accept -> JvmDiagnosticsHttpClient(desktopDiagnosticsRoute(activeOptions())).getText(url, accept) },
        ),
        store = store,
        environment = ::environment,
        serverProbe = serverProbe,
        connectivityUrl = connectivityUrl,
        detectCountry = {
            // Through TUN the app's own request would come out of the tunnel and name its country instead.
            if (directIsConnectOnly()) null else directCountryCode(JvmDiagnosticsHttpClient(DiagnosticsRoute.Direct))
        },
    )

    fun host(
        catalog: () -> DesktopCheckerCatalog,
        tunnelRunning: () -> Boolean,
        onConnect: (Int) -> Unit,
    ) = DesktopCheckerHost(model, catalog, ::directIsConnectOnly, tunnelRunning, onConnect)

    private fun environment(): CheckerEnvironment {
        val route = desktopDiagnosticsRoute(activeOptions())
        val tunnel = (route as? DiagnosticsRoute.Socks)?.let { JvmProbeRoute(it) }
        val jvm = JvmReachabilityProbe(routes = { path -> if (path == ProbePath.Direct) JvmProbeRoute(DiagnosticsRoute.Direct) else tunnel })
        val direct: ReachabilityProbe = if (directIsConnectOnly()) {
            ConnectOnlyProbe { host, port ->
                withContext(Dispatchers.IO) { coreConnect(host, port, ConnectTimeoutMillis).getOrNull() }
            }
        } else {
            jvm
        }
        val probe = ReachabilityProbe { address, path -> if (path == ProbePath.Direct) direct.probe(address, path) else jvm.probe(address, path) }
        return CheckerEnvironment(probe, tunnel = tunnel != null)
    }

    override fun close() {
        model.check.stop()
        model.search.stop()
        scope.cancel()
    }

    private companion object {
        const val ConnectTimeoutMillis = 8_000
    }
}

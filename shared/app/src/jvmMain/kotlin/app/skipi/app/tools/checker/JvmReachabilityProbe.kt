// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import app.skipi.app.tools.DiagnosticsNetworkBinding
import app.skipi.app.tools.DiagnosticsRoute
import app.skipi.app.tools.javaProxy
import app.skipi.app.tools.withSocksAuthenticator
import features.tools.reachability.CheckAddress
import features.tools.reachability.ProbeResult
import features.tools.reachability.ProbeStage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import utils.runCatchingCancellable
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** How one probe path reaches the network on a JVM host. */
data class JvmProbeRoute(
    val route: DiagnosticsRoute,
    val binding: DiagnosticsNetworkBinding = DiagnosticsNetworkBinding.None,
)

/**
 * [ReachabilityProbe] over java.net. [routes] gives the way for each path, or null when the host has none right now:
 * that path then fails instead of falling back to another one. Redirects are not followed, so a "not in your region"
 * redirect is seen; its target is kept with the body for the markers to match.
 */
class JvmReachabilityProbe(
    private val routes: (ProbePath) -> JvmProbeRoute?,
    // Short: a connection that hangs is tried again, and a blocked site would otherwise hold the check up.
    private val timeoutMillis: Int = 5_000,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ReachabilityProbe {
    override suspend fun probe(address: CheckAddress, path: ProbePath): ProbeResult {
        val way = routes(path) ?: return ProbeResult.Failed(ProbeStage.Connect)
        return withContext(ioDispatcher) {
            runCatchingCancellable {
                way.route.withSocksAuthenticator {
                    when (address) {
                        is CheckAddress.Web -> web(address.url, way)
                        is CheckAddress.Socket -> socket(address, way)
                    }
                }
            }.getOrElse { error -> ProbeResult.Failed(stageOf(error, secure = address is CheckAddress.Web && address.url.startsWith("https"))) }
        }
    }

    private fun web(url: String, way: JvmProbeRoute): ProbeResult {
        val target = URI(url).toURL()
        val connection = when (val route = way.route) {
            is DiagnosticsRoute.Socks -> target.openConnection(route.javaProxy()) as HttpURLConnection
            DiagnosticsRoute.Direct -> way.binding.openConnection(target) ?: target.openConnection() as HttpURLConnection
        }
        try {
            connection.connectTimeout = timeoutMillis
            connection.readTimeout = timeoutMillis
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("User-Agent", UserAgent)
            connection.setRequestProperty("Accept", "text/html,application/json,*/*")
            val started = System.nanoTime()
            val status = connection.responseCode
            val millis = (System.nanoTime() - started) / 1_000_000
            val stream = if (status >= 400) connection.errorStream else runCatching { connection.inputStream }.getOrNull()
            val location = connection.getHeaderField("Location")?.let { "Location: $it\n" }.orEmpty()
            return ProbeResult.Answered(status, location + stream.readStart(), millis)
        } finally {
            connection.disconnect()
        }
    }

    private fun socket(address: CheckAddress.Socket, way: JvmProbeRoute): ProbeResult {
        val socket = when (val route = way.route) {
            is DiagnosticsRoute.Socks -> Socket(route.javaProxy())
            DiagnosticsRoute.Direct -> way.binding.createSocket() ?: Socket()
        }
        socket.use {
            // Through the tunnel the proxy resolves the name, as apps' connections do.
            val endpoint = if (way.route is DiagnosticsRoute.Socks) {
                InetSocketAddress.createUnresolved(address.host, address.port)
            } else {
                InetSocketAddress(address.host, address.port).also { if (it.isUnresolved) throw UnknownHostException(address.host) }
            }
            val started = System.nanoTime()
            it.connect(endpoint, timeoutMillis)
            return ProbeResult.Connected((System.nanoTime() - started) / 1_000_000)
        }
    }

    private fun InputStream?.readStart(): String {
        if (this == null) return ""
        return use { input ->
            val buffer = ByteArray(BodyLimit)
            var read = 0
            runCatching {
                while (read < BodyLimit) {
                    val count = input.read(buffer, read, BodyLimit - read)
                    if (count < 0) break
                    read += count
                }
            }
            buffer.decodeToString(0, read)
        }
    }

    private companion object {
        const val BodyLimit = 4096
        const val UserAgent =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    }
}

/**
 * The stage a failure points at. A reset during an HTTPS exchange is counted as TLS: that is how filtering by the
 * server name usually shows.
 */
internal fun stageOf(error: Throwable, secure: Boolean): ProbeStage = when (error) {
    is UnknownHostException -> ProbeStage.Dns
    is SocketTimeoutException -> ProbeStage.Timeout
    is SSLException -> ProbeStage.Tls
    is ConnectException, is NoRouteToHostException -> ProbeStage.Connect
    is SocketException -> if (secure && error.message.orEmpty().contains("reset", ignoreCase = true)) ProbeStage.Tls else ProbeStage.Connect
    else -> ProbeStage.Http
}

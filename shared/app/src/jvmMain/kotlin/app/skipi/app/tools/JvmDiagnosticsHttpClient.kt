// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools

import engine.network.readUtf8Limited
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import utils.runCatchingCancellable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/**
 * HTTP GET over the host-chosen [route]; any failure, any non-200 answer (redirects are not followed) and any body
 * over 64 KiB is reported as null. Cancellation is not a failure and propagates.
 */
class JvmDiagnosticsHttpClient(
    private val route: DiagnosticsRoute,
    private val binding: DiagnosticsNetworkBinding = DiagnosticsNetworkBinding.None,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onFailure: (url: String, error: Throwable) -> Unit = { _, _ -> },
) : DiagnosticsHttpClient, DiagnosticsLatencyProbe {
    override suspend fun getText(url: String, accept: String): String? = withContext(ioDispatcher) {
        runCatchingCancellable {
            route.withSocksAuthenticator {
                val connection = open(url)
                try {
                    connection.connectTimeout = ConnectTimeoutMillis
                    connection.readTimeout = ReadTimeoutMillis
                    connection.instanceFollowRedirects = false
                    connection.setRequestProperty("User-Agent", RequestUserAgent)
                    connection.setRequestProperty("Accept", accept)
                    connection.connect()
                    if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                        null
                    } else {
                        connection.inputStream.use { input ->
                            input.readUtf8Limited(MaxBodyBytes) { IOException("The answer is over $MaxBodyBytes bytes") }
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }.getOrElse { error ->
            onFailure(url, error)
            null
        }
    }

    override suspend fun measureMillis(url: String, timeoutMillis: Long): Long? = withContext(ioDispatcher) {
        runCatchingCancellable {
            route.withSocksAuthenticator {
                val connection = open(url)
                try {
                    connection.connectTimeout = timeoutMillis.toInt()
                    connection.readTimeout = timeoutMillis.toInt()
                    connection.instanceFollowRedirects = false
                    connection.setRequestProperty("User-Agent", RequestUserAgent)
                    val startedAt = System.nanoTime()
                    val code = connection.responseCode
                    val elapsed = (System.nanoTime() - startedAt) / 1_000_000
                    if (code in 200..399) elapsed else null
                } finally {
                    connection.disconnect()
                }
            }
        }.getOrElse { error ->
            onFailure(url, error)
            null
        }
    }

    private fun open(url: String): HttpURLConnection {
        val target = URI(url).toURL()
        return when (route) {
            is DiagnosticsRoute.Socks -> target.openConnection(route.javaProxy()) as HttpURLConnection
            // A binding that returns null opts out of binding; one that throws failed to bind, and that
            // surfaces as a failed request instead of silently measuring the default route.
            DiagnosticsRoute.Direct -> binding.openConnection(target) ?: target.openConnection() as HttpURLConnection
        }
    }

    private companion object {
        const val ConnectTimeoutMillis = 10_000
        const val ReadTimeoutMillis = 15_000
        const val MaxBodyBytes = 64 * 1024
        const val RequestUserAgent =
            "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    }
}

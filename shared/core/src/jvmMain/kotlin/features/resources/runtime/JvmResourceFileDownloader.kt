// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.runtime

import engine.network.SocksProxyEndpoint
import engine.network.withSocksProxyAuthenticator
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.URI
import java.net.URL
import java.net.URLConnection

/**
 * How one download attempt reaches a server when no SOCKS proxy is configured, for example through the VPN
 * network. One instance serves every redirect of an attempt, so it may keep what it found out.
 */
interface ResourceFileDirectRoute {
    fun open(url: URL): URLConnection = url.openConnection()

    /**
     * Called when asking for the status failed with [error]. Returns true after switching to another route,
     * which is worth one more connection; with false the error stands.
     */
    fun switchAfter(error: SocketException): Boolean = false
}

/** The system's own routing. */
private object SystemResourceFileRoute : ResourceFileDirectRoute

/**
 * The resource-file download both clients make with [HttpURLConnection]: through the SOCKS proxy when one is
 * given, falling back to a direct connection on I/O failures, redirects and retries by
 * [ResourceFileDownloadTransfer]. The host publishes the file and may route the direct connections.
 */
class JvmResourceFileDownloader(
    private val publishAtomically: (File, (OutputStream) -> Unit) -> Unit,
    private val onProxyFallback: () -> Unit,
    private val beginRoute: () -> ResourceFileDirectRoute = { SystemResourceFileRoute },
) {
    fun download(
        url: String,
        target: File,
        proxy: SocksProxyEndpoint? = null,
        userAgent: String? = null,
        validators: ResourceFileValidators? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): ResourceFileDownloadResult {
        var result: ResourceFileDownloadResult? = null
        runResourceFileDownloadWithProxyFallback(
            proxy = proxy,
            usernameOf = SocksProxyEndpoint::username,
            withAuthenticator = { selectedProxy, block ->
                withSocksProxyAuthenticator(
                    port = selectedProxy.port,
                    username = selectedProxy.username,
                    password = selectedProxy.password,
                    block = block,
                )
            },
            onProxyFallback = onProxyFallback,
            downloadViaProxy = { selectedProxy ->
                result = transfer(target, selectedProxy, userAgent).download(url, validators, onProgress)
            },
            downloadDirect = {
                result = transfer(target, null, userAgent).download(url, validators, onProgress)
            },
        )
        return result ?: error("Download ended without a result")
    }

    private fun transfer(
        target: File,
        proxy: SocksProxyEndpoint?,
        userAgent: String?,
    ): ResourceFileDownloadTransfer = ResourceFileDownloadTransfer(
        attempts = ResourceFileDownloadAttemptFactory {
            val route = beginRoute()
            object : ResourceFileDownloadConnectionOpener {
                override fun open(uri: URI) = UrlResourceFileDownloadConnection(uri, proxy, userAgent, route, emptyMap())

                override fun open(uri: URI, requestHeaders: Map<String, String>) =
                    UrlResourceFileDownloadConnection(uri, proxy, userAgent, route, requestHeaders)
            }
        },
        publishAtomically = { write -> publishAtomically(target, write) },
        isCancelled = ResourceFileDownloadCancellation::isCancelled,
        throwIfCancelled = ResourceFileDownloadCancellation::throwIfCancelled,
    )
}

/** Adapts one URLConnection while the shared transfer follows redirects and retries. */
private class UrlResourceFileDownloadConnection(
    private val uri: URI,
    private val proxy: SocksProxyEndpoint?,
    private val userAgent: String?,
    private val route: ResourceFileDirectRoute,
    private val requestHeaders: Map<String, String>,
) : ResourceFileDownloadConnection {
    private var connection = open()

    override val responseCode: Int
        get() {
            ResourceFileDownloadCancellation.track(connection)
            ResourceFileDownloadCancellation.throwIfCancelled()
            return try {
                connection.responseCode
            } catch (error: SocketException) {
                if (!route.switchAfter(error)) throw error
                ResourceFileDownloadCancellation.untrack(connection)
                connection.disconnect()
                connection = open()
                ResourceFileDownloadCancellation.track(connection)
                connection.responseCode
            }
        }

    override val location: String?
        get() = connection.getHeaderField("Location")

    override val contentLength: Long
        get() = connection.contentLengthLong

    override val inputStream: InputStream
        get() = connection.inputStream

    override fun header(name: String): String? = connection.getHeaderField(name)

    override fun disconnect() {
        ResourceFileDownloadCancellation.untrack(connection)
        connection.disconnect()
    }

    private fun open(): HttpURLConnection {
        val url = uri.toURL()
        val connection = if (proxy != null) url.openConnection(proxy.toJavaProxy()) else route.open(url)
        return (connection as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = false
            requestMethod = "GET"
            setRequestProperty("User-Agent", userAgent ?: ResourceFileDefaultUserAgent)
            requestHeaders.forEach(::setRequestProperty)
        }
    }
}

private const val ResourceFileDefaultUserAgent = "SKIPI/1.0"

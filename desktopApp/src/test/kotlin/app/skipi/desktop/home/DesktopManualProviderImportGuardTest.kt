// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * CRIT-01: provider URLs inside a manually imported Mihomo document come from the document, not from the user.
 * They are fetched as automatic resources: never from a local or private address, and without the device identity.
 */
class DesktopManualProviderImportGuardTest {
    private data class SentRequest(val url: String, val headerNames: Set<String>)

    @Test
    fun providersPointingAtLocalOrPrivateAddressesAreNeverRequested() {
        val sent = importProviders(
            "http://127.0.0.1:9/provider.yaml",
            "http://169.254.169.254/provider.yaml",
            "http://192.168.0.1/provider.yaml",
        )

        assertEquals(emptyList(), sent.map(SentRequest::url))
    }

    @Test
    fun aPublicProviderIsRequestedWithoutDeviceHeaders() {
        // An IPv6 documentation address (3fff::/20): passes the address guard without a name lookup.
        val sent = importProviders("https://[3fff::1]/provider.yaml")

        assertEquals(1, sent.size, "the public provider should be requested once: $sent")
        val identity = sent.single().headerNames
            .map(String::lowercase)
            .filter { it == "x-hwid" || it.startsWith("x-device") || it == "x-client" }
        assertTrue(identity.isEmpty(), "device identity was sent to a provider URL: $identity")
    }

    /** Runs the real manual import over fake network seams and returns every request that would have left. */
    private fun importProviders(vararg urls: String): List<SentRequest> = runBlocking {
        val sent = CopyOnWriteArrayList<SentRequest>()
        val fetcher = DesktopSubscriptionFetcher(
            client = lazy { recordingClient(sent) },
            urlConnectionFactory = { url, _ -> recordingConnection(url, sent) },
        )
        val yaml = buildString {
            appendLine("proxy-providers:")
            urls.forEachIndexed { index, url ->
                appendLine("  p$index:")
                appendLine("    type: http")
                appendLine("    url: \"$url\"")
            }
        }
        val settings = DesktopAppSettings(
            sendDeviceHeaders = true,
            installationUuid = "00000000-0000-4000-8000-000000000000",
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            withTimeout(30_000) { runner(settings, fetcher, scope).run(DesktopProxyImportInput.Clipboard(yaml)) }
        } finally {
            scope.cancel()
        }
        sent.toList()
    }

    private fun runner(
        appSettings: DesktopAppSettings,
        fetcher: DesktopSubscriptionFetcher,
        scope: CoroutineScope,
    ): DesktopProxyImportRunner {
        var servers = DesktopServerLibrary()
        var subscriptions = DesktopSubscriptionLibrary()
        var configs = DesktopConfigLibrary()
        var settings = appSettings
        val application = createDesktopSharedApplication(
            scope = scope,
            settings = DesktopSettingsRepository(
                readSettings = { settings },
                saveSettings = { settings = it; Result.success(Unit) },
                publishSettings = { settings = it },
                readServers = { servers },
                saveServers = { servers = it; Result.success(Unit) },
                publishServers = { servers = it },
                readConfigs = { configs },
                saveConfigs = { configs = it; Result.success(Unit) },
                publishConfigs = { configs = it },
            ),
            proxyServers = DesktopProxyServerRepository(
                initialLibrary = servers,
                readLibrary = { servers },
                saveLibrary = { servers = it; Result.success(Unit) },
                publishLibrary = { servers = it },
            ),
            subscriptions = DesktopSubscriptionRepository(
                initialLibrary = subscriptions,
                readLibrary = { subscriptions },
                saveLibrary = { subscriptions = it; Result.success(Unit) },
                publishLibrary = { subscriptions = it },
            ),
            trafficConfigs = DesktopTrafficConfigRepository(
                initialLibrary = configs,
                readLibrary = { configs },
                saveLibrary = { configs = it; Result.success(Unit) },
                publishLibrary = { configs = it },
            ),
            runtime = DesktopRuntimeStateRepository { app.skipi.app.runtime.AppRuntimeState() },
            routing = DesktopRoutingRepository(
                initialSettings = settings,
                readSettings = { settings },
                saveSettings = { Result.success(Unit) },
                publishSettings = { settings = it },
            ),
        )
        return DesktopProxyImportRunner(
            readSettings = { settings },
            readServers = { servers },
            readSubscriptions = { subscriptions },
            publishSubscriptions = { subscriptions = it },
            readConfigs = { configs },
            publishConfigs = { configs = it },
            store = application.store,
            fetcher = fetcher,
            isTunnelRunning = { false },
            requestReconnect = {},
        )
    }

    private fun recordingConnection(url: URL, sent: MutableList<SentRequest>): HttpURLConnection =
        object : HttpURLConnection(url) {
            private val headers = mutableSetOf<String>()
            override fun setRequestProperty(key: String, value: String) {
                headers += key
            }
            override fun connect() = Unit
            override fun disconnect() = Unit
            override fun usingProxy() = false
            override fun getResponseCode(): Int {
                sent += SentRequest(url.toString(), headers.toSet())
                return 200
            }
            override fun getInputStream(): InputStream = ByteArrayInputStream("proxies: []".toByteArray())
            override fun getHeaderFields(): Map<String, List<String>> = emptyMap()
        }

    private fun recordingClient(sent: MutableList<SentRequest>): HttpClient = object : HttpClient() {
        override fun cookieHandler() = java.util.Optional.empty<java.net.CookieHandler>()
        override fun connectTimeout() = java.util.Optional.empty<Duration>()
        override fun followRedirects() = Redirect.NEVER
        override fun proxy() = java.util.Optional.empty<java.net.ProxySelector>()
        override fun sslContext(): javax.net.ssl.SSLContext = javax.net.ssl.SSLContext.getDefault()
        override fun sslParameters() = javax.net.ssl.SSLParameters()
        override fun authenticator() = java.util.Optional.empty<java.net.Authenticator>()
        override fun version() = Version.HTTP_1_1
        override fun executor() = java.util.Optional.empty<java.util.concurrent.Executor>()

        @Suppress("UNCHECKED_CAST")
        override fun <T> send(request: HttpRequest, responseBodyHandler: HttpResponse.BodyHandler<T>): HttpResponse<T> {
            sent += SentRequest(request.uri().toString(), request.headers().map().keys.toSet())
            return object : HttpResponse<InputStream> {
                override fun statusCode() = 200
                override fun request() = request
                override fun previousResponse() = java.util.Optional.empty<HttpResponse<InputStream>>()
                override fun headers() = java.net.http.HttpHeaders.of(emptyMap()) { _, _ -> true }
                override fun body(): InputStream = ByteArrayInputStream("proxies: []".toByteArray())
                override fun sslSession() = java.util.Optional.empty<javax.net.ssl.SSLSession>()
                override fun uri() = request.uri()
                override fun version() = Version.HTTP_1_1
            } as HttpResponse<T>
        }

        override fun <T> sendAsync(
            request: HttpRequest,
            responseBodyHandler: HttpResponse.BodyHandler<T>,
        ): java.util.concurrent.CompletableFuture<HttpResponse<T>> = throw UnsupportedOperationException()

        override fun <T> sendAsync(
            request: HttpRequest,
            responseBodyHandler: HttpResponse.BodyHandler<T>,
            pushPromiseHandler: HttpResponse.PushPromiseHandler<T>?,
        ): java.util.concurrent.CompletableFuture<HttpResponse<T>> = throw UnsupportedOperationException()
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import android.app.Application
import com.sun.net.httpserver.HttpServer
import features.proxy.server.usecase.ProxyServerImportSource
import features.proxy.server.usecase.importProxyServersFromText
import features.subscription.SubscriptionAgeCrypto
import features.subscription.SubscriptionFetchResponse
import features.subscription.runtime.AndroidSubscriptionFetchOptions
import features.subscription.runtime.AndroidSubscriptionFetcher
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A provider URL comes from the imported document, not from the user. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ManualImportProviderFetchTest {
    @Test
    fun aProviderIsFetchedAsAnAutomaticResourceWithoutDeviceHeaders() = runBlocking {
        val requests = mutableListOf<Pair<AndroidSubscriptionFetchOptions, Boolean>>()
        val urls = mutableListOf<String>()
        val fetcher = manualImportProviderUrlFetcher(timeoutSeconds = 7) { url, _, options, automaticResource ->
            urls += url
            requests += options to automaticResource
            SubscriptionFetchResponse(body = RemoteProvider)
        }

        val result = importProxyServersFromText(document(ProviderUrl), ProxyServerImportSource.Clipboard, fetcher)

        assertEquals(listOf(ProviderUrl), urls)
        val (options, automaticResource) = requests.single()
        assertEquals(true, automaticResource)
        assertEquals(false, options.sendDeviceHeaders)
        assertEquals(false, options.useRunningProxy)
        assertEquals(7, options.timeoutSeconds)
        assertEquals(listOf("Inline node", "Remote node"), result.servers.map { it.getInfo().remarks })
    }

    @Test
    fun aLoopbackProviderIsNeverRequested() = runBlocking {
        val requests = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        server.createContext("/") { exchange ->
            requests.incrementAndGet()
            val body = RemoteProvider.toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val subscriptionFetcher = AndroidSubscriptionFetcher("import-test", UnusedAgeCrypto)
            val fetcher = manualImportProviderUrlFetcher(timeoutSeconds = 4) { url, userAgent, options, automatic ->
                subscriptionFetcher.fetchResponse(url, userAgent, options, automaticResource = automatic)
            }

            val result = importProxyServersFromText(
                document("http://127.0.0.1:${server.address.port}/provider.yaml"),
                ProxyServerImportSource.Clipboard,
                fetcher,
            )

            assertEquals(0, requests.get())
            assertEquals(listOf("Inline node"), result.servers.map { it.getInfo().remarks })
        } finally {
            server.stop(0)
        }
    }

    private fun document(providerUrl: String) = """
        proxy-providers:
          remote:
            type: http
            url: "$providerUrl"
        proxies:
          - name: Inline node
            type: socks5
            server: inline.example.com
            port: 1080
    """.trimIndent()
}

private const val ProviderUrl = "https://provider.example.com/nodes.yaml"

private val RemoteProvider = """
    proxies:
      - name: Remote node
        type: socks5
        server: remote.example.com
        port: 1080
""".trimIndent()

private val UnusedAgeCrypto = object : SubscriptionAgeCrypto {
    override fun publicKey(secretKey: String): String = error("age is not used")
    override fun decryptArmored(text: String, secretKey: String): String = error("age is not used")
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.runtime

import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.io.File
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.URL
import java.net.URLConnection
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class JvmResourceFileDownloaderTest {
    @BeforeTest
    fun resetCancellation() {
        ResourceFileDownloadCancellation.begin()
    }

    @Test
    fun aRouteThatSwitchesAfterASocketFailureIsAskedForANewConnection() {
        val published = ByteArrayOutputStream()
        var opened = 0
        var switched = false
        val route = object : ResourceFileDirectRoute {
            override fun open(url: URL): URLConnection {
                opened++
                return FakeConnection(url, fails = !switched)
            }

            override fun switchAfter(error: SocketException): Boolean {
                switched = true
                return true
            }
        }
        val downloader = JvmResourceFileDownloader(
            publishAtomically = { _, write -> write(published) },
            onProxyFallback = { error("there is no proxy") },
            beginRoute = { route },
        )

        downloader.download("https://example.com/geoip.dat", File("unused"))

        assertEquals(2, opened)
        assertEquals("body", published.toString(Charsets.UTF_8.name()))
    }

    @Test
    fun aFileTheServerSaysIsUnchangedIsNotDownloadedAgain() = withServer { server, requests ->
        val published = ByteArrayOutputStream()
        val downloader = JvmResourceFileDownloader(
            publishAtomically = { _, write -> write(published) },
            onProxyFallback = { error("there is no proxy") },
        )
        val url = "http://127.0.0.1:${server.address.port}/geosite.dat"

        val first = downloader.download(url, File("unused"))
        val second = downloader.download(url, File("unused"), validators = (first as ResourceFileDownloadResult.Downloaded).validators)

        assertEquals(ResourceFileValidators(etag = "\"v1\"", lastModified = "Wed, 02 Dec 2026 10:00:00 GMT"), first.validators)
        assertEquals(ResourceFileDownloadResult.NotModified, second)
        assertEquals(listOf(null, "\"v1\""), requests.map { it.first })
        assertEquals(listOf(null, "Wed, 02 Dec 2026 10:00:00 GMT"), requests.map { it.second })
        assertEquals("body", published.toString(Charsets.UTF_8.name()))
    }

    @Test
    fun anUnchangedFileWhoseVersionIsGoneIsFetchedWhole() {
        val asked = mutableListOf<ResourceFileValidators?>()
        val validators = ResourceFileValidators(etag = "\"v1\"")
        val result = downloadUnlessUnchanged(validators, keepUnchanged = { false }) { sent ->
            asked += sent
            if (sent != null) ResourceFileDownloadResult.NotModified else ResourceFileDownloadResult.Downloaded(ResourceFileValidators())
        }

        assertEquals(listOf(validators, null), asked)
        assertEquals(ResourceFileDownloadResult.Downloaded(ResourceFileValidators()), result)
    }

    @Test
    fun anUnchangedFileThatIsKeptIsNotFetchedAgain() {
        var downloads = 0
        val result = downloadUnlessUnchanged(ResourceFileValidators(etag = "x"), keepUnchanged = { true }) {
            downloads++
            ResourceFileDownloadResult.NotModified
        }

        assertEquals(1, downloads)
        assertEquals(ResourceFileDownloadResult.NotModified, result)
    }

    private fun withServer(block: (HttpServer, List<Pair<String?, String?>>) -> Unit) {
        val requests = java.util.concurrent.CopyOnWriteArrayList<Pair<String?, String?>>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val etag = exchange.requestHeaders.getFirst("If-None-Match")
            requests += etag to exchange.requestHeaders.getFirst("If-Modified-Since")
            exchange.responseHeaders.add("ETag", "\"v1\"")
            exchange.responseHeaders.add("Last-Modified", "Wed, 02 Dec 2026 10:00:00 GMT")
            if (etag == "\"v1\"") {
                exchange.sendResponseHeaders(304, -1)
            } else {
                exchange.sendResponseHeaders(200, 4)
                exchange.responseBody.use { it.write("body".toByteArray()) }
            }
            exchange.close()
        }
        server.start()
        try {
            block(server, requests)
        } finally {
            server.stop(0)
        }
    }

    private class FakeConnection(url: URL, private val fails: Boolean) : HttpURLConnection(url) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = if (fails) throw SocketException("blocked") else 200
        override fun getHeaderField(name: String?): String? = null
        override fun getContentLengthLong() = 4L
        override fun getInputStream() = "body".byteInputStream()
    }
}

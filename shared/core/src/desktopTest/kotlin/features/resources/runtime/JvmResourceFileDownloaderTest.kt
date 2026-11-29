// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.runtime

import java.io.ByteArrayOutputStream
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

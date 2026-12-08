// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class GeoInstallerTest {
    private val site = geoDat(geoEntry("CATEGORY-RU", 300_000), geoEntry("GOOGLE", 10))
    private val url = "https://provider.example/geosite.dat"

    @Test
    fun aLinkIsDownloadedOnceHoweverManyAskAndThenServes() = withInstaller({ _, target, onProgress ->
        Thread.sleep(100)
        onProgress(10, site.size.toLong())
        target.writeBytes(site)
    }) { installer, library, downloads ->
        val results = listOf(async { installer.install(listOf(url)) }, async { installer.install(listOf(url)) }).awaitAll()

        assertEquals(listOf(true, true), results)
        assertEquals(1, downloads.get())
        assertEquals(listOf("category-ru", "google"), library.codes(GeoLibrary.urlSource(url)))
        assertTrue(installer.state.value.isEmpty())
    }

    @Test
    fun theProgressOfADownloadIsShownWhileItRuns() {
        val release = CompletableDeferred<Unit>()
        withInstaller({ _, target, onProgress ->
            onProgress(1_000, 4_000)
            runBlocking { release.await() }
            target.writeBytes(site)
        }) { installer, _, _ ->
            val running = async(Dispatchers.IO) { installer.install(listOf(url)) }
            val shown = waitFor { installer.state.value.singleOrNull()?.takeIf { it.downloadedBytes == 1_000L } }
            assertEquals(4_000L, shown.totalBytes)
            assertEquals("geosite.dat", shown.name)
            release.complete(Unit)
            assertTrue(running.await())
        }
    }

    @Test
    fun aFailureStaysShownUntilItIsRetried() {
        val attempts = AtomicInteger()
        withInstaller({ _, target, _ ->
            if (attempts.incrementAndGet() == 1) throw IOException("HTTP 503")
            target.writeBytes(site)
        }) { installer, library, _ ->
            assertFalse(installer.install(listOf(url)))
            val failed = installer.state.value.single()
            assertEquals("HTTP 503", failed.failure)

            assertTrue(installer.retry())

            assertTrue(installer.state.value.isEmpty())
            assertNotNull(library.version(GeoLibrary.urlSource(url)))
        }
    }

    @Test
    fun somethingThatIsNotAGeoFileFailsTheInstall() = withInstaller({ _, target, _ -> target.writeText("<html>blocked</html>") }) { installer, _, _ ->
        assertFalse(installer.install(listOf(url)))
        assertTrue(installer.state.value.single().failure!!.isNotBlank())
    }

    @Test
    fun aLinkThatAlreadyServesIsNotDownloaded() = withInstaller({ _, _, _ -> error("must not download") }) { installer, library, downloads ->
        library.save(url, site.inputStream())
        assertTrue(installer.install(listOf(url)))
        assertEquals(0, downloads.get())
    }

    @Test
    fun aDismissedFailureIsNoLongerShown() = withInstaller({ _, _, _ -> throw IOException("offline") }) { installer, _, _ ->
        installer.install(listOf(url))
        installer.dismiss(url)
        assertTrue(installer.state.value.isEmpty())
    }

    private fun <T : Any> waitFor(read: () -> T?): T {
        repeat(200) {
            read()?.let { return it }
            Thread.sleep(10)
        }
        error("Condition never met")
    }

    private fun withInstaller(
        download: (String, File, (Long, Long) -> Unit) -> Unit,
        block: suspend CoroutineScope.(GeoInstaller, GeoLibrary, AtomicInteger) -> Unit,
    ) {
        val root = Files.createTempDirectory("geo-installer").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val library = GeoLibrary(root, { null })
            val downloads = AtomicInteger()
            val installer = GeoInstaller(library, scope) { link, target, onProgress ->
                downloads.incrementAndGet()
                download(link, target, onProgress)
            }
            runBlocking { block(installer, library, downloads) }
        } finally {
            scope.cancel()
            root.deleteRecursively()
        }
    }
}

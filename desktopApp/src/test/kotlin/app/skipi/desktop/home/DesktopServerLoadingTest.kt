// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import features.proxy.server.model.VLESS
import features.proxy.server.model.encodePersistedProxyServer
import app.skipi.app.model.SubscriptionCatalog
import java.nio.file.Files
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.runBlocking

/** The first frame does not wait for a large library to be decoded. */
class DesktopServerLoadingTest {
    /** Holds back the background work until the test lets it run. */
    private class HeldDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks.add(block)
        }

        fun run() {
            while (tasks.isNotEmpty()) tasks.removeFirst().run()
        }
    }

    private fun stored(id: Int) = DesktopStoredProxyServer(
        id = id,
        serverJson = VLESS(remarks = "Node $id", id = "uuid-$id", server = "node$id.example", port = "443")
            .encodePersistedProxyServer(),
    )

    private val opaque = DesktopStoredProxyServer(id = 3, serverJson = """{"protocol":"from-the-future","payload":{}}""")
    private val library = DesktopServerLibrary(selectedServerId = 2, servers = listOf(stored(1), stored(2), opaque))

    private class Scene(content: @Composable () -> Unit) : AutoCloseable {
        private val scene = ImageComposeScene(width = 20, height = 20)
        private var time = 0L

        init {
            scene.setContent(content)
            frame()
        }

        fun frame() {
            repeat(3) {
                time += 16_000_000L
                scene.render(time)
            }
        }

        override fun close() = scene.close()
    }

    @Test
    fun theLibraryIsDecodedInTheBackgroundAndOnlyThenCountsAsLoaded() {
        val background = HeldDispatcher()
        val decoded = mutableListOf<Int>()
        var ready = true
        Scene { ready = rememberDesktopServersDecoded(library, background) { decoded += it.id } }.use { scene ->
            assertFalse(ready)
            assertEquals(emptyList(), decoded)

            background.run()
            scene.frame()

            assertTrue(ready)
            assertEquals(listOf(1, 2, 3), decoded)
        }
    }

    @Test
    fun anEmptyLibraryHasNothingToWaitFor() {
        val seen = mutableListOf<Boolean>()
        Scene { seen += rememberDesktopServersDecoded(DesktopServerLibrary(), HeldDispatcher()) }.use {
            assertTrue(seen.first())
        }
    }

    @Test
    fun aLibraryThatChangesWhileLoadingIsDecodedAndOnceLoadedStaysLoaded() {
        val background = HeldDispatcher()
        val decoded = mutableListOf<Int>()
        var current by mutableStateOf(library)
        val seen = mutableListOf<Boolean>()
        Scene { seen += rememberDesktopServersDecoded(current, background) { decoded += it.id } }.use { scene ->
            current = library.copy(servers = library.servers + stored(4))
            scene.frame()
            background.run()
            scene.frame()
            assertTrue(seen.last())
            assertTrue(4 in decoded)

            seen.clear()
            current = library.copy(servers = library.servers + stored(4) + stored(5))
            scene.frame()
            assertFalse(false in seen)
        }
    }

    @Test
    fun theRepositoryShowsNoServersUntilTheyAreDecodedAndThenAllOfThem() {
        var decodedServers by mutableStateOf(false)
        lateinit var repository: DesktopProxyServerRepository
        Scene {
            repository = rememberDesktopServerRepository(decodedServers, { library }, { error("No save expected") }, {})
        }.use { scene ->
            assertEquals(emptyList(), repository.servers.value)

            decodedServers = true
            scene.frame()

            assertEquals(listOf(1, 2), repository.servers.value.map { it.id })
        }
    }

    @Test
    fun changesArrivingWhileLoadingKeepTheWholeStoredLibrary() {
        val path = Files.createTempDirectory("skipi-loading").resolve("servers.json")
        var current by mutableStateOf(library)
        lateinit var repository: DesktopProxyServerRepository
        Scene {
            repository = rememberDesktopServerRepository(
                serversDecoded = false,
                readLibrary = { current },
                saveLibrary = { DesktopServerLibraries.save(path, it) },
                publishLibrary = { current = it },
            )
        }.use { scene ->
            // Network automation picks a server, an import adds one, a refresh or deletion removes one.
            repository.selectAndCommit(1)
            scene.frame()
            repository.updateLibrary { latest -> DesktopServerLibraries.add(latest, VLESS(remarks = "Imported", server = "n.example", port = "443", id = "u")) }
            runBlocking { repository.remove(2) }
            scene.frame()

            val saved = DesktopServerLibraries.load(path).getOrThrow()
            assertEquals(listOf(1, 4, 3), saved.servers.map { it.id })
            assertEquals(opaque.serverJson.filterNot(Char::isWhitespace), saved.servers[2].serverJson.filterNot(Char::isWhitespace))
            assertEquals(current, saved)
        }
    }

    @Test
    fun homeGetsNoListsAndKeepsTheRememberedGroupUntilTheServersAreDecoded() {
        var decodedServers by mutableStateOf(false)
        val store = DesktopLastGroupStore(Files.createTempDirectory("skipi-group"))
        val lists = DesktopHomeLists(
            servers = library,
            subscriptions = DesktopSubscriptionLibraries.addOrReplace(DesktopSubscriptionLibrary(), "https://sub.example/list", "SKIPI"),
            catalog = SubscriptionCatalog(nextSubscriptionId = 8),
            loaded = true,
            lastGroupStore = store,
        )
        lateinit var shown: DesktopHomeLists
        Scene { DesktopServerListsGate(decodedServers, lists) { shown = it } }.use { scene ->
            assertFalse(shown.loaded)
            assertEquals(emptyList(), shown.servers.servers)
            // A subscription shown without its servers could be deleted without stopping the tunnel they run.
            assertEquals(emptyList(), shown.subscriptions.subscriptions)
            assertEquals(SubscriptionCatalog(), shown.catalog)
            assertNull(shown.lastGroupStore)

            decodedServers = true
            scene.frame()

            assertEquals(lists, shown)
        }
    }
}

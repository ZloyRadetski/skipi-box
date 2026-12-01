// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.AppState
import app.skipi.app.model.RoutingConfigRecord
import features.proxy.server.model.Socks
import features.proxy.server.model.encodePersistedProxyServer
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import platform.LocalProxyXrayConfigOptions

/** A new Desktop install starts with the profile a new Android install starts with. */
class DesktopDefaultProfileTest {
    private fun withDataFolder(block: (Path) -> Unit) {
        val folder = Files.createTempDirectory("desktop-default-profile")
        try {
            block(folder)
        } finally {
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun aNewInstallStartsWithTheAndroidDefaultProfileSelected() = withDataFolder { folder ->
        val android = AppState()

        val library = DesktopConfigLibraries.loadFromDataFolder(folder).getOrThrow()

        val profile = library.configs.single()
        assertEquals(android.trafficConfigs.single().id, profile.id)
        assertEquals("Default", profile.name)
        assertEquals(android.trafficConfigs.single().rawConfig, profile.content)
        assertEquals(android.activeTrafficConfigId, library.selectedConfigId)
        assertEquals(android.nextTrafficConfigId, library.nextConfigId)
        // Saved at once: the next start finds other files and would no longer see a new install.
        assertEquals(library, DesktopConfigLibraries.load(folder.resolve("configs.json")).getOrThrow())
    }

    @Test
    fun aDataFolderThatDoesNotExistYetIsANewInstall() = withDataFolder { folder ->
        val dataFolder = folder.resolve("SKIPI")

        assertEquals("Default", DesktopConfigLibraries.loadFromDataFolder(dataFolder).getOrThrow().configs.single().name)
        assertTrue(Files.exists(dataFolder.resolve("configs.json")))
    }

    @Test
    fun anExistingInstallWithoutProfilesGetsNone() {
        listOf("settings.json", "servers.json", "subscriptions.json").forEach { existing ->
            withDataFolder { folder ->
                Files.writeString(folder.resolve(existing), "{}")

                assertEquals(DesktopConfigLibrary(), DesktopConfigLibraries.loadFromDataFolder(folder).getOrThrow(), existing)
                assertFalse(Files.exists(folder.resolve("configs.json")), existing)
            }
        }
    }

    @Test
    fun anExistingProfileFileWithoutProfilesStaysEmpty() = withDataFolder { folder ->
        DesktopConfigLibraries.save(folder.resolve("configs.json"), DesktopConfigLibrary()).getOrThrow()

        assertTrue(DesktopConfigLibraries.loadFromDataFolder(folder).getOrThrow().configs.isEmpty())
    }

    @Test
    fun anUnreadableProfileFileIsReportedAndLeftInPlace() = withDataFolder { folder ->
        val path = folder.resolve("configs.json")
        Files.writeString(path, "not json")

        assertTrue(DesktopConfigLibraries.loadFromDataFolder(folder).isFailure)
        assertEquals("not json", Files.readString(path))
    }

    @Test
    fun theDefaultProfileBuildsATunnelConfigWithItsDns() = withDataFolder { folder ->
        val library = DesktopConfigLibraries.loadFromDataFolder(folder).getOrThrow()
        val server = Socks(remarks = "Server", server = "server.example.com", port = "1080")

        val generated = checkNotNull(
            buildDesktopSelectedServerConfigWithBridge(
                serverLibrary = DesktopServerLibrary(
                    selectedServerId = 1,
                    servers = listOf(DesktopStoredProxyServer(1, server.encodePersistedProxyServer())),
                ),
                configLibrary = library,
                routing = RoutingConfigRecord(),
                options = LocalProxyXrayConfigOptions(socksPort = 19_086),
                trafficConfigContentById = emptyMap(),
                subscriptionPingUrl = "",
                latencyByServerId = emptyMap(),
            ),
        ).getOrThrow()

        assertContains(generated.json, "94.140.14.14")
        assertTrue(generated.unappliedRules.isEmpty(), generated.unappliedRules.toString())
    }
}

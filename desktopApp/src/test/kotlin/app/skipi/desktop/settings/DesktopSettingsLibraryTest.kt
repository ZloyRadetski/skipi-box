// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.modes.ProxyServerListSortDefault
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.proxyHomeSortModeFromAndroidValue
import app.skipi.app.home.toAndroidValue
import java.nio.file.Files
import java.util.Comparator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import platform.DefaultLocalHttpProxyPort
import platform.DefaultLocalSocksPort
import features.routing.model.RouteRule
import features.updater.AppUpdateChannel

class DesktopSettingsLibraryTest {
    @Test
    fun roundTripsNormalizedSettings() {
        val directory = Files.createTempDirectory("skipi-settings-")
        try {
            val path = directory.resolve("settings.json")
            val settings = DesktopAppSettings(
                localProxyPort = 20_480,
                localHttpProxyPort = 20_481,
                useWindowsSystemProxy = false,
                localProxyListenAddress = " 0.0.0.0 ",
                coreLogLevel = " INFO ",
                subscriptionFetchTimeoutSeconds = 45,
                proxyServerListSort = ProxyHomeSortMode.Latency.toAndroidValue(),
                themeMode = DesktopThemeMode.Amoled,
                compactHome = true,
                showTunnelMemory = false,
                confirmDeletion = false,
            )

            DesktopSettingsLibraries.save(path, settings).getOrThrow()

            val loaded = DesktopSettingsLibraries.load(path).getOrThrow()
            assertEquals(
                settings.copy(
                    localProxyListenAddress = "0.0.0.0",
                    coreLogLevel = "info",
                ),
                loaded,
            )
            assertEquals(ProxyHomeSortMode.Latency, proxyHomeSortModeFromAndroidValue(loaded.proxyServerListSort))
        } finally {
            deleteTree(directory)
        }
    }

    @Test
    fun rejectsInvalidPortTimeoutAndBlankListenAddressWhenSaving() {
        val directory = Files.createTempDirectory("skipi-settings-invalid-")
        try {
            val path = directory.resolve("settings.json")

            assertTrue(
                DesktopSettingsLibraries.save(
                    path,
                    DesktopAppSettings(localProxyPort = 0),
                ).isFailure,
            )
            assertTrue(
                DesktopSettingsLibraries.save(
                    path,
                    DesktopAppSettings(localProxyPort = 65_536),
                ).isFailure,
            )
            assertTrue(
                DesktopSettingsLibraries.save(
                    path,
                    DesktopAppSettings(localHttpProxyPort = 0),
                ).isFailure,
            )
            assertTrue(
                DesktopSettingsLibraries.save(
                    path,
                    DesktopAppSettings(localHttpProxyPort = DefaultLocalSocksPort),
                ).isFailure,
            )
            assertTrue(
                DesktopSettingsLibraries.save(
                    path,
                    DesktopAppSettings(subscriptionFetchTimeoutSeconds = 9),
                ).isFailure,
            )
            assertTrue(
                DesktopSettingsLibraries.save(
                    path,
                    DesktopAppSettings(subscriptionFetchTimeoutSeconds = 121),
                ).isFailure,
            )
            assertTrue(
                DesktopSettingsLibraries.save(
                    path,
                    DesktopAppSettings(localProxyListenAddress = "   "),
                ).isFailure,
            )
        } finally {
            deleteTree(directory)
        }
    }

    @Test
    fun missingBlankAndMalformedFilesHaveSafeDefaultOrFailureResults() {
        val directory = Files.createTempDirectory("skipi-settings-load-")
        try {
            val path = directory.resolve("settings.json")

            assertEquals(DesktopAppSettings(), DesktopSettingsLibraries.load(path).getOrThrow())
            assertEquals(ProxyServerListSortDefault, DesktopAppSettings().proxyServerListSort)

            Files.writeString(path, "   \n")
            assertEquals(DesktopAppSettings(), DesktopSettingsLibraries.load(path).getOrThrow())

            Files.writeString(path, "{ not-json }")
            assertTrue(DesktopSettingsLibraries.load(path).isFailure)
        } finally {
            deleteTree(directory)
        }
    }

    @Test
    fun unknownPersistedHomeSortValueFallsBackToAndroidDefault() {
        assertEquals(ProxyHomeSortMode.Default, proxyHomeSortModeFromAndroidValue(Int.MIN_VALUE))
    }

    @Test
    fun normalizesLoadedLegacyWhitespaceAndTimeout() {
        val directory = Files.createTempDirectory("skipi-settings-normalize-")
        try {
            val path = directory.resolve("settings.json")
            Files.writeString(
                path,
                """
                {
                  "localProxyPort": $DefaultLocalSocksPort,
                  "localHttpProxyPort": 0,
                  "localProxyListenAddress": "   ",
                  "coreLogLevel": " INFO ",
                  "subscriptionUserAgent": "  ",
                  "subscriptionFetchTimeoutSeconds": 1
                }
                """.trimIndent(),
            )

            assertEquals(
                DesktopAppSettings(
                    localProxyListenAddress = "127.0.0.1",
                    coreLogLevel = "info",
                    subscriptionFetchTimeoutSeconds = 10,
                    // The file predates the change of these defaults, so it keeps the old ones.
                    showTunnelMemory = true,
                    fontFamilyMode = null,
                    bottomBarSize = null,
                    themeMode = DesktopThemeMode.Dark,
                ),
                DesktopSettingsLibraries.load(path).getOrThrow(),
            )
        } finally {
            deleteTree(directory)
        }
    }

    @Test
    fun repairsLegacySocksPortThatWouldCollideWithNewHttpProxyPort() {
        val directory = Files.createTempDirectory("skipi-settings-legacy-http-")
        try {
            val path = directory.resolve("settings.json")
            Files.writeString(path, "{\"localProxyPort\": $DefaultLocalHttpProxyPort}")

            val settings = DesktopSettingsLibraries.load(path).getOrThrow()

            assertEquals(DefaultLocalHttpProxyPort, settings.localProxyPort)
            assertEquals(DefaultLocalHttpProxyPort + 1, settings.localHttpProxyPort)
        } finally {
            deleteTree(directory)
        }
    }

    @Test
    fun keepsLanSocksListenerSeparateFromWindowsHttpProxy() {
        val settings = DesktopAppSettings(
            localProxyListenAddress = "192.168.1.10",
            useWindowsSystemProxy = true,
        ).normalized(
            validate = true,
            supportsWindowsSystemProxy = true,
        )

        assertEquals("192.168.1.10", settings.localProxyListenAddress)
        assertTrue(settings.useWindowsSystemProxy)
    }

    @Test
    fun onlyEnablesWindowsSystemProxyOnWindowsHosts() {
        val normalized = DesktopAppSettings(useWindowsSystemProxy = true).normalized(
            supportsWindowsSystemProxy = false,
        )

        assertFalse(normalized.useWindowsSystemProxy)
    }

    @Test
    fun roundTripsHomeDisplayOptionsWithNonDefaultValues() {
        val directory = Files.createTempDirectory("skipi-settings-home-")
        try {
            val path = directory.resolve("settings.json")
            val settings = DesktopAppSettings(
                compactHome = true,
                showTunnelMemory = false,
                pinConnectionPanelOnHome = true,
                classicShowFloatingPowerButton = true,
                enableAllProxyGroup = true,
                showServerSearch = true,
                enableSubscriptionSwipe = false,
                floatingButtonX = 0.25f,
                floatingButtonY = 0.5f,
            )

            DesktopSettingsLibraries.save(path, settings).getOrThrow()
            val loaded = DesktopSettingsLibraries.load(path).getOrThrow()

            assertTrue(loaded.compactHome)
            assertFalse(loaded.showTunnelMemory)
            assertTrue(loaded.pinConnectionPanelOnHome)
            assertTrue(loaded.classicShowFloatingPowerButton)
            assertTrue(loaded.enableAllProxyGroup)
            assertTrue(loaded.showServerSearch)
            assertFalse(loaded.enableSubscriptionSwipe)
            assertEquals(0.25f, loaded.floatingButtonX)
            assertEquals(0.5f, loaded.floatingButtonY)
            assertEquals(settings, loaded)
        } finally {
            deleteTree(directory)
        }
    }

    @Test
    fun updateChannelRoundTripsAndOlderOrUnknownValuesMeanStable() {
        val directory = Files.createTempDirectory("skipi-settings-channel-")
        try {
            val path = directory.resolve("settings.json")
            assertEquals(AppUpdateChannel.Stable, DesktopAppSettings().appUpdateChannel)

            val settings = DesktopAppSettings(appUpdateChannelId = AppUpdateChannel.Nightly.id)
            DesktopSettingsLibraries.save(path, settings).getOrThrow()
            assertEquals(AppUpdateChannel.Nightly, DesktopSettingsLibraries.load(path).getOrThrow().appUpdateChannel)

            Files.writeString(path, """{"localProxyPort":10808}""")
            assertEquals(AppUpdateChannel.Stable, DesktopSettingsLibraries.load(path).getOrThrow().appUpdateChannel)

            Files.writeString(path, """{"appUpdateChannelId":"weekly"}""")
            assertEquals(AppUpdateChannel.Stable, DesktopSettingsLibraries.load(path).getOrThrow().appUpdateChannel)
        } finally {
            deleteTree(directory)
        }
    }

    @Test
    fun routingFieldsRoundTripAndOlderSettingsJsonGetsRoutingDefaults() {
        val directory = Files.createTempDirectory("skipi-settings-routing-")
        try {
            val path = directory.resolve("settings.json")
            val settings = DesktopAppSettings(
                routeDomainStrategy = 3,
                defaultRouteOutboundTag = "direct",
                routeRules = listOf(
                    RouteRule(
                        id = 5,
                        remarks = "local domains",
                        outboundTag = "direct",
                        domain = listOf("domain:example.com"),
                        enabled = false,
                    ),
                ),
                nextRouteRuleId = 11,
            )

            DesktopSettingsLibraries.save(path, settings).getOrThrow()
            assertEquals(settings, DesktopSettingsLibraries.load(path).getOrThrow())

            Files.writeString(path, """{"localProxyPort":10808,"themeMode":"Dark"}""")
            val legacy = DesktopSettingsLibraries.load(path).getOrThrow()
            assertEquals(0, legacy.routeDomainStrategy)
            assertEquals("proxy", legacy.defaultRouteOutboundTag)
            assertTrue(legacy.routeRules.isEmpty())
            assertEquals(10, legacy.nextRouteRuleId)
        } finally {
            deleteTree(directory)
        }
    }

    @Test
    fun loadsOldJsonMissingNewHomeFieldsAndPreservesDefaultsAndLegacyValues() {
        val directory = Files.createTempDirectory("skipi-settings-old-")
        try {
            val path = directory.resolve("settings.json")
            Files.writeString(
                path,
                """
                {
                  "compactHome": true,
                  "showTunnelMemory": false
                }
                """.trimIndent(),
            )

            val loaded = DesktopSettingsLibraries.load(path).getOrThrow()
            assertTrue(loaded.compactHome)
            assertFalse(loaded.showTunnelMemory)
            assertFalse(loaded.pinConnectionPanelOnHome)
            assertFalse(loaded.classicShowFloatingPowerButton)
            assertFalse(loaded.enableAllProxyGroup)
            assertFalse(loaded.showServerSearch)
            assertTrue(loaded.enableSubscriptionSwipe)

            Files.writeString(
                path,
                """
                {
                  "compactHome": false,
                  "showTunnelMemory": true
                }
                """.trimIndent(),
            )
            val loadedClassic = DesktopSettingsLibraries.load(path).getOrThrow()
            assertFalse(loadedClassic.compactHome)
            assertTrue(loadedClassic.showTunnelMemory)
            assertFalse(loadedClassic.pinConnectionPanelOnHome)
            assertFalse(loadedClassic.classicShowFloatingPowerButton)
            assertFalse(loadedClassic.enableAllProxyGroup)
            assertFalse(loadedClassic.showServerSearch)
            assertTrue(loadedClassic.enableSubscriptionSwipe)
        } finally {
            deleteTree(directory)
        }
    }

    @Test
    fun aSettingsFileFromBeforeTheColumnsSettingWasRemovedStillLoads() {
        val directory = Files.createTempDirectory("skipi-settings-columns-")
        try {
            val path = directory.resolve("settings.json")

            Files.writeString(path, """{"proxyServerListColumns": 3, "compactHome": true}""")
            assertTrue(DesktopSettingsLibraries.load(path).getOrThrow().compactHome)
        } finally {
            deleteTree(directory)
        }
    }

    private fun deleteTree(directory: java.nio.file.Path) {
        Files.walk(directory).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
        }
    }
}

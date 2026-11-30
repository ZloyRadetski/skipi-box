// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.AppState
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * A new install starts with Android's defaults. A settings file written before they changed keeps what its user has
 * been seeing: it left out every value equal to the old default.
 */
class DesktopSettingsDefaultsTest {
    @Test
    fun aNewInstallStartsWithAndroidDefaults() = withSettingsFile { path ->
        val settings = DesktopSettingsLibraries.load(path).getOrThrow()

        assertAndroidDefaults(settings)
    }

    @Test
    fun anEmptyFileCountsAsANewInstall() = withSettingsFile { path ->
        Files.writeString(path, "")

        assertAndroidDefaults(DesktopSettingsLibraries.load(path).getOrThrow())
    }

    @Test
    fun anOlderFileKeepsTheValuesItsUserHasBeenSeeing() = withSettingsFile { path ->
        Files.writeString(path, """{"hapticsEnabled": false}""")

        val settings = DesktopSettingsLibraries.load(path).getOrThrow()

        assertOldDefaults(settings)
        assertEquals(false, settings.hapticsEnabled)
    }

    @Test
    fun theOldValuesSurviveSaving() = withSettingsFile { path ->
        Files.writeString(path, "{}")

        DesktopSettingsLibraries.save(path, DesktopSettingsLibraries.load(path).getOrThrow()).getOrThrow()

        assertOldDefaults(DesktopSettingsLibraries.load(path).getOrThrow())
    }

    @Test
    fun choicesWrittenInAnOlderFileAreKept() = withSettingsFile { path ->
        Files.writeString(
            path,
            """{"subscriptionFetchTimeoutSeconds": 45, "showTunnelMemory": false, "fontFamilyMode": 3, "bottomBarSize": 0}""",
        )

        val settings = DesktopSettingsLibraries.load(path).getOrThrow()

        assertEquals(45, settings.subscriptionFetchTimeoutSeconds)
        assertEquals(false, settings.showTunnelMemory)
        assertEquals(3, settings.fontFamilyMode)
        assertEquals(0, settings.bottomBarSize)
    }

    @Test
    fun theNewDefaultsOfANewInstallSurviveSaving() = withSettingsFile { path ->
        DesktopSettingsLibraries.save(path, DesktopSettingsLibraries.load(path).getOrThrow()).getOrThrow()

        assertAndroidDefaults(DesktopSettingsLibraries.load(path).getOrThrow())
    }

    @Test
    fun resetSettingsStayNewSettingsAfterSaving() = withSettingsFile { path ->
        DesktopSettingsLibraries.save(path, DesktopAppSettings()).getOrThrow()

        assertAndroidDefaults(DesktopSettingsLibraries.load(path).getOrThrow())
    }

    private fun assertAndroidDefaults(settings: DesktopAppSettings) {
        val android = AppState()
        assertEquals(android.subscriptionFetchTimeoutSeconds, settings.subscriptionFetchTimeoutSeconds)
        assertEquals(android.showTunnelMemoryOnHome, settings.showTunnelMemory)
        assertEquals(android.fontFamilyMode, settings.fontFamilyMode)
        assertEquals(android.bottomBarSize, settings.bottomBarSize)
    }

    private fun assertOldDefaults(settings: DesktopAppSettings) {
        assertEquals(30, settings.subscriptionFetchTimeoutSeconds)
        assertEquals(true, settings.showTunnelMemory)
        assertNull(settings.fontFamilyMode)
        assertNull(settings.bottomBarSize)
    }

    private fun withSettingsFile(block: (Path) -> Unit) {
        val folder = Files.createTempDirectory("desktop-defaults")
        try {
            block(folder.resolve("settings.json"))
        } finally {
            folder.toFile().deleteRecursively()
        }
    }
}

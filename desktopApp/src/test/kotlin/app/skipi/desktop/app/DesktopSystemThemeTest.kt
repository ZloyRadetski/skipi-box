// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.model.AppearanceSettings
import app.skipi.ui.onboarding.OnboardingAppearance
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Desktop follows the system theme as Android does: new installs start with it. */
class DesktopSystemThemeTest {
    private val noCustomColors = AppearanceSettings(dynamicColors = false)

    @Test
    fun aNewInstallFollowsTheSystemAndAnOlderFileStaysDark() {
        val folder = Files.createTempDirectory("desktop-theme")
        try {
            val path = folder.resolve("settings.json")
            assertEquals(DesktopThemeMode.System, DesktopSettingsLibraries.load(path).getOrThrow().themeMode)

            Files.writeString(path, "{}")
            assertEquals(DesktopThemeMode.Dark, DesktopSettingsLibraries.load(path).getOrThrow().themeMode)

            DesktopSettingsLibraries.save(path, DesktopAppSettings()).getOrThrow()
            assertEquals(DesktopThemeMode.System, DesktopSettingsLibraries.load(path).getOrThrow().themeMode)
        } finally {
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun theSystemThemeTakesTheColorsOfTheSystemChoice() {
        assertEquals(
            desktopAppearanceColors(DesktopThemeMode.Dark, noCustomColors),
            desktopAppearanceColors(DesktopThemeMode.System, noCustomColors, systemDark = true),
        )
        assertEquals(
            desktopAppearanceColors(DesktopThemeMode.Light, noCustomColors),
            desktopAppearanceColors(DesktopThemeMode.System, noCustomColors, systemDark = false),
        )
    }

    @Test
    fun theAppearanceScreenShowsAndWritesTheSystemTheme() {
        val system = DesktopAppSettings(themeMode = DesktopThemeMode.System)
        assertEquals(app.modes.ColorModeSystem, system.toAppearanceSettingsState().colorMode)

        val dark = DesktopAppSettings(themeMode = DesktopThemeMode.Dark)
        val written = dark.withAppearanceState(dark.toAppearanceSettingsState().copy(colorMode = app.modes.ColorModeSystem))

        assertEquals(DesktopThemeMode.System, written.themeMode)
        assertTrue(desktopAppearanceSettingsCapabilities().systemTheme)
    }

    @Test
    fun theColorModeOfABackupKeepsTheSystemTheme() {
        assertEquals(DesktopThemeMode.System, desktopThemeModeOfColorMode(app.modes.ColorModeSystem))
    }

    @Test
    fun onboardingOffersAndKeepsTheSystemTheme() {
        val state = DesktopAppSettings(themeMode = DesktopThemeMode.System).toOnboardingState(0, 0)

        assertTrue(state.showSystemAppearance)
        assertEquals(OnboardingAppearance.System, state.appearance)
        assertEquals(
            DesktopThemeMode.System,
            DesktopAppSettings(themeMode = DesktopThemeMode.Light)
                .withOnboardingAppearance(OnboardingAppearance.System)
                .themeMode,
        )
    }
}

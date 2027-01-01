// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.onboarding.OnboardingAccentColors
import app.skipi.ui.onboarding.OnboardingAppearance
import app.skipi.ui.onboarding.OnboardingBottomBarSize
import app.skipi.ui.onboarding.OnboardingLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopOnboardingTest {
    @Test
    fun stateReflectsPersistedSettingsAndHidesAndroidOnlyOptions() {
        val settings = DesktopAppSettings(
            themeMode = DesktopThemeMode.Amoled,
            languageTag = "ru",
            bottomBarSize = 0,
        )

        val state = settings.toOnboardingState(serverCount = 3)

        assertEquals(OnboardingAppearance.Amoled, state.appearance)
        assertEquals(OnboardingLanguage.Russian, state.language)
        assertEquals(OnboardingBottomBarSize.Small, state.bottomBarSize)
        assertEquals(3, state.proxyServerCount)
        assertFalse(state.showPermissionsStep)
        assertFalse(state.qrScanAvailable)
        assertTrue(state.showSystemAppearance)
    }

    @Test
    fun theWelcomeScreenSetsTheAccentAndShowsTheChosenOne() {
        val fresh = DesktopAppSettings()
        assertEquals(-1, fresh.toOnboardingState(0).accentSeedIndex)

        val lime = fresh.withOnboardingAccent(OnboardingAccentColors.size)
        assertEquals(OnboardingAccentColors.last(), lime.customAccentColor)
        assertTrue(lime.customColorsEnabled)
        assertFalse(lime.dynamicColors)
        assertEquals(OnboardingAccentColors.size, lime.toOnboardingState(0).accentSeedIndex)

        val system = lime.withOnboardingAccent(0)
        assertTrue(system.dynamicColors)
        assertEquals(null, system.customAccentColor)
        assertEquals(0, system.toOnboardingState(0).accentSeedIndex)
    }

    @Test
    fun theAccentColoursFillTheirRows() {
        assertEquals(0, OnboardingAccentColors.size % 4)
        assertEquals(OnboardingAccentColors.size, OnboardingAccentColors.toSet().size)
    }

    @Test
    fun customDesktopThemesAreReportedAsOther() {
        assertEquals(
            OnboardingAppearance.Other,
            DesktopAppSettings(themeMode = DesktopThemeMode.Sunset).toOnboardingState(0).appearance,
        )
    }

    @Test
    fun choicesAreWrittenBackToDesktopSettings() {
        val base = DesktopAppSettings()
        assertEquals(DesktopThemeMode.Light, base.withOnboardingAppearance(OnboardingAppearance.Light).themeMode)
        assertEquals(DesktopThemeMode.Amoled, base.withOnboardingAppearance(OnboardingAppearance.Amoled).themeMode)
        assertEquals("zh", base.withOnboardingLanguage(OnboardingLanguage.Chinese).languageTag)
        assertEquals(null, base.copy(languageTag = "ru").withOnboardingLanguage(OnboardingLanguage.FollowSystem).languageTag)
        assertEquals(2, base.withOnboardingBottomBarSize(OnboardingBottomBarSize.Large).bottomBarSize)
    }

    @Test
    fun finishingMarksOnboardingCompleted() {
        assertFalse(DesktopAppSettings().onboardingCompleted)
        assertTrue(DesktopAppSettings().withOnboardingCompleted().onboardingCompleted)
    }
}

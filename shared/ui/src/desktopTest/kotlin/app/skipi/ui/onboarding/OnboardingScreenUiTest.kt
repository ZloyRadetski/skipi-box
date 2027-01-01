// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.unit.dp
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.onboarding_clipboard_import_btn
import app.skipi.ui.resources.onboarding_next
import app.skipi.ui.resources.onboarding_perm_grant
import app.skipi.ui.resources.onboarding_perm_granted
import app.skipi.ui.resources.option_follow_system
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OnboardingScreenUiTest {
    private val next = runBlocking { getString(Res.string.onboarding_next) }
    private val grant = runBlocking { getString(Res.string.onboarding_perm_grant) }
    private val granted = runBlocking { getString(Res.string.onboarding_perm_granted) }
    private val followSystem = runBlocking { getString(Res.string.option_follow_system) }
    private val importNow = runBlocking { getString(Res.string.onboarding_clipboard_import_btn) }

    private var batteryRequests = 0
    private val accents = mutableListOf<Int>()
    private var importResult: OnboardingImportResult? = null

    private var state by mutableStateOf(
        SkipiOnboardingState(
            permissions = OnboardingPermissionState(vpnGranted = true, batteryOptimizationIgnored = false),
            accentSeedIndex = 1,
            // The theme choice has a "follow system" of its own; without it the only one left is the accent's.
            showSystemAppearance = false,
        ),
    )

    private val actions = SkipiOnboardingActions(
        onFinish = {},
        onLanguageSelected = {},
        onAppearanceSelected = {},
        onAccentSelected = { accents += it },
        onBottomBarSizeSelected = {},
        onOpenTelegram = {},
        onCopyTelegram = { _, _ -> },
        onRequestVpnPermission = {},
        onRequestNotificationPermission = {},
        onRequestBatteryPermission = { batteryRequests++ },
        onReadClipboard = { "https://sub.example.com/abc" },
        onImportText = { _, _ -> importResult },
        onScanQr = { null },
    )

    private fun ComposeUiTest.showStep(step: OnboardingStep, width: Dp = 400.dp) {
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                Box(Modifier.size(width, 800.dp)) { SkipiOnboardingScreen(state, actions) }
            }
        }
        repeat(onboardingSteps(state).indexOf(step)) {
            onNodeWithText(next).performClick()
            waitForIdle()
        }
    }

    @Test
    fun backgroundWorkCountsAsAllowedOnlyWhenTheSystemSaysSo() = runComposeUiTest {
        showStep(OnboardingStep.Permissions)

        onNodeWithText(grant).performScrollTo().performClick()
        waitForIdle()

        assertEquals(1, batteryRequests)
        // Asking is not the answer: the user may have refused, and the card must still offer the button.
        onNodeWithText(grant).assertExists()

        state = state.copy(permissions = state.permissions.copy(batteryOptimizationIgnored = true))
        waitForIdle()
        onNodeWithText(grant).assertDoesNotExist()
        // The label follows a check mark.
        assertEquals(2, onAllNodesWithText(granted, substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun theSystemAccentIsOfferedByName() = runComposeUiTest {
        showStep(OnboardingStep.Appearance)

        onNodeWithText(followSystem).performScrollTo().performClick()

        assertEquals(listOf(0), accents)
    }

    /** They filled the width of the window: on a monitor each colour was a circle of some 600dp. */
    @Test
    fun theAccentColoursStaySmallOnAWideWindow() = runDesktopComposeUiTest(width = 2600, height = 800) {
        showStep(OnboardingStep.Appearance, width = 2560.dp)
        val dots = accentBounds()

        assertEquals(1, dots.map { it.top }.distinct().size)
        dots.forEach { assertEquals(48f, it.width.value, 1f) }
    }

    @Test
    fun theAccentColoursFillTwoRowsOnAPhone() = runComposeUiTest {
        showStep(OnboardingStep.Appearance)
        val dots = accentBounds()

        assertEquals(2, dots.map { it.top }.distinct().size)
        assertEquals(4, dots.map { it.left }.distinct().size)
        dots.forEach { assertEquals(71f, it.width.value, 1f) }
    }

    private fun ComposeUiTest.accentBounds() = OnboardingAccentColors.indices.map { index ->
        onNodeWithTag(onboardingAccentTag(index + 1)).getUnclippedBoundsInRoot()
    }

    @Test
    fun anImportedSubscriptionIsShownByNameWithItsServers() = runComposeUiTest {
        importResult = OnboardingImportResult.Subscription("Provider", 34)
        showStep(OnboardingStep.Import)

        onNodeWithText(importNow).performScrollTo().performClick()
        waitForIdle()

        onNodeWithText("Provider").assertExists()
        onNodeWithText("34", substring = true).assertExists()
        // It is done: the same link is not offered again.
        onNodeWithText(importNow).assertDoesNotExist()
    }

    @Test
    fun aFailedImportSaysWhyAndCanBeTriedAgain() = runComposeUiTest {
        importResult = OnboardingImportResult.Failed("HTTP 404")
        showStep(OnboardingStep.Import)

        onNodeWithText(importNow).performScrollTo().performClick()
        waitForIdle()

        onNodeWithText("HTTP 404").assertExists()
        onNodeWithText(importNow).assertExists()
    }
}

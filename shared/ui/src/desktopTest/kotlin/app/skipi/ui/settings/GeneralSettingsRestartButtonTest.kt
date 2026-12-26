// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class GeneralSettingsRestartButtonTest {
    @Test
    fun theRestartButtonIsThereOnlyWhileARestartIsPendingAndRunsIt() = runComposeUiTest {
        var pending by mutableStateOf(false)
        var restarts = 0
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                Box(Modifier.size(500.dp, 420.dp)) {
                    SkipiGeneralSettingsScreen(
                        state = GeneralSettingsState(
                            languageMode = GeneralSettingsValues.LanguageSystem,
                            enableHaptics = true,
                            enableTrafficStatsNotification = false,
                            trafficStatsNotificationRefreshIntervalSeconds = GeneralSettingsValues.MinTrafficRefreshSeconds,
                            enableResourceFileNotifications = false,
                            enableDeletionConfirmation = true,
                            enableBroadcastControl = false,
                        ),
                        padding = PaddingValues(),
                        isWideScreen = true,
                        onSettingsChange = {},
                        onBack = {},
                        onOpenUrlSchemes = {},
                        onOpenBackupReset = {},
                        capabilities = GeneralSettingsCapabilities.Desktop,
                        onRestart = if (pending) ({ restarts++ }) else null,
                    )
                }
            }
        }
        onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag(GeneralSettingsGraphicsSwitchTag))
        onNodeWithTag(GeneralSettingsRestartButtonTag).assertDoesNotExist()

        // The switch is near the end of the page: in a low window the button must not appear below the edge.
        pending = true
        waitForIdle()
        onNodeWithTag(GeneralSettingsRestartButtonTag).assertIsDisplayed().performClick()
        assertEquals(1, restarts)

        pending = false
        waitForIdle()
        onNodeWithTag(GeneralSettingsRestartButtonTag).assertDoesNotExist()
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.settings_kill_switch_off
import app.skipi.ui.resources.settings_kill_switch_on
import app.skipi.ui.resources.settings_kill_switch_summary
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

/** Only Android can block connections without the VPN: the row says what it answered and opens its settings. */
@OptIn(ExperimentalTestApi::class)
class VpnSettingsLeakBlockingTest {
    private fun rowReads(leakBlocking: Boolean?, expected: StringResource) = runComposeUiTest {
        var opened = 0
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                Box(Modifier.size(400.dp, 1600.dp)) {
                    SkipiVpnSettingsScreen(
                        state = VpnSettingsState(
                            tunSummary = "", hevTunEnabled = true, strictFullTunnelEnabled = false,
                            autoConnectOnAppOpen = false, autoConnectOnBoot = false, leakBlocking = leakBlocking,
                            batteryOptimizationUnrestricted = true, wakeLockEnabled = false,
                            seamlessNetworkSwitchingEnabled = false,
                        ),
                        labels = rememberVpnSettingsLabels(),
                        padding = PaddingValues(),
                        isWideScreen = false,
                        onBack = {}, onOpenTunSettings = {}, onHevTunChange = {}, onStrictFullTunnelChange = {},
                        onAutoConnectOnOpenChange = {}, onAutoConnectOnBootChange = {},
                        onBatteryOptimizationChange = {}, onWakeLockChange = {}, onSeamlessSwitchingChange = {},
                        onOpenKillSwitch = { opened++ }, onOpenNetworkAutomation = {},
                    )
                }
            }
        }
        val summary = runBlocking { getString(expected) }
        onNode(hasScrollToNodeAction()).performScrollToNode(hasText(summary))
        onNodeWithText(summary).performClick()
        assertEquals(1, opened)
    }

    @Test
    fun onIsReported() = rowReads(true, Res.string.settings_kill_switch_on)

    @Test
    fun offIsReported() = rowReads(false, Res.string.settings_kill_switch_off)

    @Test
    fun withoutAnAnswerTheRowSaysWhereToSwitchItOn() = rowReads(null, Res.string.settings_kill_switch_summary)
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import kotlin.test.Test
import kotlin.test.assertTrue

class PinnedServerMarkTest {
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun aPinnedServerIsMarkedByAnIconAtTheEndAboveItsPing() = runComposeUiTest {
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                SkipiProxyServerCompactListCard(
                    state = SkipiProxyServerCompactListCardState(
                        flag = null, title = "Berlin", summary = "a.example:443", protocol = "vless",
                        protocolColor = Color.Blue, transport = null, transportTextColor = Color.White,
                        transportContainerColor = Color.Gray, selected = false, inSubscriptionGroup = false,
                        latencyText = "42 ms", latencyTesting = false, latencyColor = Color.Green,
                        progressColor = Color.Blue, isStrategyGroup = false, isDragging = false, pinned = true,
                    ),
                    colors = SkipiProxyServerCompactListCardColors(Color.White, Color.LightGray),
                    titleFontWeight = FontWeight.Medium,
                    latencyFontWeight = FontWeight.Medium,
                    onSelect = {},
                    onLongPress = {},
                    overlay = {},
                    modifier = Modifier.width(360.dp),
                )
            }
        }
        // The title is the server's name alone.
        val title = onNodeWithText("Berlin", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val ping = onNodeWithText("42 ms", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val mark = onNodeWithTag(PinnedServerMarkTag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(mark.left >= title.right, "right of the title: $mark $title")
        assertTrue(mark.bottom <= ping.top, "above the ping: $mark $ping")
        assertTrue(kotlin.math.abs(mark.right - ping.right) < 1f, "at the same edge as the ping: $mark $ping")
    }
}

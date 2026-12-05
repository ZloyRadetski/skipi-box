// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import kotlin.test.Test

class SkipiMenuWidthTest {
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun aMenuOfShortRowsIsNotAThinStrip() = runComposeUiTest {
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                val section = SkipiMenuSection(listOf(SkipiMenuItem(title = "1s"), SkipiMenuItem(title = "5s")))
                Box { SkipiMenu(expanded = true, onDismissRequest = {}, sections = listOf(section)) }
            }
        }
        waitForIdle()
        onNodeWithText("1s").assertWidthIsAtLeast(200.dp)
    }
}

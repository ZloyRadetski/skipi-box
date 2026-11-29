// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.custom_themes_options
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import features.config.CustomThemeShare
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class CustomThemesDialogRemovalTest {
    private val theme = CustomThemeShare(
        name = "Example theme",
        dark = true,
        accent = 0xFF3B82F6,
        background = 0xFF000000,
        surface = 0xFF111111,
        surfaceVariant = 0xFF222222,
        text = 0xFFFFFFFF,
        textSecondary = 0xFFAAAAAA,
    )

    @Test
    fun theOptionsOfAThemeThatDisappearsCloseAndStayClosed() = runComposeUiTest {
        val saved = AppearanceSettingsState().withCustomThemes(listOf(theme))
        var state by mutableStateOf(saved)
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                Column(Modifier.size(500.dp, 600.dp).verticalScroll(rememberScrollState())) {
                    CustomThemesSection(
                        state = state,
                        onSettingsChange = { change -> state = change(state) },
                        onCopyText = { _, _ -> },
                    )
                }
            }
        }
        val optionsTitle = runBlocking { getString(Res.string.custom_themes_options) }
        onNodeWithText("⋯").performClick()
        waitForIdle()
        onNodeWithText(optionsTitle).assertExists()

        state = saved.withCustomThemes(emptyList())
        waitForIdle()
        onNodeWithText(optionsTitle).assertDoesNotExist()

        state = saved
        waitForIdle()
        onNodeWithText(optionsTitle).assertDoesNotExist()
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import app.skipi.ui.settings.search.SettingsSearchAnchor
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.Icons
import app.skipi.ui.resources.*
import app.skipi.ui.components.SkipiDropdownPreference
import app.skipi.ui.resources.Res
import org.jetbrains.compose.resources.stringResource
import androidx.compose.runtime.Composable
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference

/** Colour mode, fonts, app icon and the Material You switches. */
@Composable
internal fun AppearanceThemeSection(
    state: AppearanceSettingsState,
    onSettingsChange: ((AppearanceSettingsState) -> AppearanceSettingsState) -> Unit,
    capabilities: AppearanceSettingsCapabilities,
    appIconTitle: String,
    onRequestAppIconSelection: () -> Unit,
) {
    val appState = state
    val updateAppState = onSettingsChange
    val colorModeOptions = listOf(
        AppearanceSettingValues.ColorModeSystem to stringResource(Res.string.option_follow_system),
        AppearanceSettingValues.ColorModeLight to stringResource(Res.string.option_light),
        AppearanceSettingValues.ColorModeDark to stringResource(Res.string.option_dark),
        AppearanceSettingValues.ColorModeAmoled to stringResource(Res.string.option_amoled),
        AppearanceSettingValues.ColorModeAurora to stringResource(Res.string.option_theme_aurora),
        AppearanceSettingValues.ColorModeSakura to stringResource(Res.string.option_theme_sakura),
        AppearanceSettingValues.ColorModeForest to stringResource(Res.string.option_theme_forest),
        AppearanceSettingValues.ColorModeSunset to stringResource(Res.string.option_theme_sunset),
    ).filter { capabilities.systemTheme || it.first != AppearanceSettingValues.ColorModeSystem }

    val customColorModeWord = stringResource(Res.string.option_custom_colors)
    val selectedColorModeIndex = colorModeOptions.indexOfFirst { (mode) ->
        AppearanceSettingValues.normalizeColorMode(mode) == AppearanceSettingValues.normalizeColorMode(appState.colorMode)
    }.coerceAtLeast(0)

    val isNamedThemeSelected = AppearanceSettingValues.isNamedColorTheme(appState.colorMode)

    val fontFamilyOptions = listOf(
        stringResource(Res.string.settings_font_family_default),
        stringResource(Res.string.settings_font_family_inter),
        stringResource(Res.string.settings_font_family_golos_text),
        stringResource(Res.string.settings_font_family_manrope),
        stringResource(Res.string.settings_font_family_jetbrains_mono),
        stringResource(Res.string.settings_font_family_climate_crisis),
        stringResource(Res.string.settings_font_family_unbounded),
        stringResource(Res.string.settings_font_family_onest),
    )

    val fontWeightOptions = listOf(
        stringResource(Res.string.settings_font_weight_default),
        stringResource(Res.string.settings_font_weight_light),
        stringResource(Res.string.settings_font_weight_normal),
        stringResource(Res.string.settings_font_weight_medium),
        stringResource(Res.string.settings_font_weight_semibold),
        stringResource(Res.string.settings_font_weight_bold),
    )

    SmallTitle(text = stringResource(Res.string.settings_theme))
    SkipiSettingsSectionCard {
        SettingsSearchAnchor("settings_color_mode") {
            SkipiDropdownPreference(
                title = stringResource(Res.string.settings_color_mode),
                startAction = settingIcon(Icons.Rounded.DarkMode),
                summary = if (isNamedThemeSelected) {
                    stringResource(Res.string.settings_theme_preset_summary)
                } else {
                    stringResource(Res.string.settings_color_mode_summary)
                },
                items = colorModeOptions.mapIndexed { index, (_, label) ->
                    if (index == selectedColorModeIndex) colorModeLabel(label, appState.enableCustomColors, customColorModeWord) else label
                },
                selectedIndex = selectedColorModeIndex,
                onSelectedIndexChange = { index ->
                    colorModeOptions.getOrNull(index)?.first?.let { mode ->
                        updateAppState { it.withColorMode(mode) }
                    }
                },
            )
        }
        if (capabilities.fonts) {
            SettingsSearchAnchor("settings_font_family") {
                SkipiDropdownPreference(
                    title = stringResource(Res.string.settings_font_family),
                    startAction = settingIcon(Icons.Rounded.TextFields),
                    items = fontFamilyOptions,
                    selectedIndex = appState.fontFamilyMode.coerceIn(0, fontFamilyOptions.lastIndex),
                    onSelectedIndexChange = { index -> updateAppState { it.copy(fontFamilyMode = index) } },
                )
            }
            SettingsSearchAnchor("settings_font_size") {
                FontSizeSliderPreference(
                    fontSizeMode = appState.fontSizeMode,
                    onFontSizeModeChange = { mode ->
                        updateAppState { it.copy(fontSizeMode = mode) }
                    },
                )
            }
            SkipiSettingsReveal(visible = AppearanceSettingValues.isFontWeightSupported(appState.fontFamilyMode)) {
                SettingsSearchAnchor("settings_font_weight") {
                    SkipiDropdownPreference(
                        title = stringResource(Res.string.settings_font_weight),
                        startAction = settingIcon(Icons.Rounded.FormatBold),
                        items = fontWeightOptions,
                        selectedIndex = appState.fontWeightMode.coerceIn(0, fontWeightOptions.lastIndex),
                        onSelectedIndexChange = { index -> updateAppState { it.copy(fontWeightMode = index) } },
                    )
                }
            }
        }
        if (capabilities.appIcon) {
            SettingsSearchAnchor("settings_app_icon") {
                ArrowPreference(
                    title = stringResource(Res.string.settings_app_icon),
                    startAction = settingIcon(Icons.Rounded.Apps),
                    summary = appIconTitle,
                    onClick = onRequestAppIconSelection,
                )
            }
        }
    }
}

/** The color mode as the row shows it: with "Custom colors" on it says so and keeps the mode the colors sit on. */
internal fun colorModeLabel(mode: String, customColorsOn: Boolean, customWord: String): String =
    if (customColorsOn) "$customWord · $mode" else mode

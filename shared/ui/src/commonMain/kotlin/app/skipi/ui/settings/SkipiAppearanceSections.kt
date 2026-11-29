// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import app.skipi.ui.settings.search.SettingsSearchAnchor
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.Icons
import app.skipi.ui.resources.*
import app.skipi.ui.components.SkipiDropdownPreference
import app.skipi.ui.resources.Res
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

/** Background style, photo and dimming. */
@Composable
internal fun AppearanceBackgroundSection(
    state: AppearanceSettingsState,
    onSettingsChange: ((AppearanceSettingsState) -> AppearanceSettingsState) -> Unit,
    capabilities: AppearanceSettingsCapabilities,
    hasCustomBackgroundPhoto: Boolean,
    onChooseBackgroundPhoto: () -> Unit,
    onRemoveBackgroundPhoto: () -> Unit,
) {
    val appState = state
    val updateAppState = onSettingsChange

    val backgroundStyleOptions = listOf(
        stringResource(Res.string.settings_background_style_classic),
        stringResource(Res.string.settings_background_style_photo),
        stringResource(Res.string.settings_background_style_connection),
        stringResource(Res.string.settings_background_style_aurora),
    )

    val backgroundDimOptions = remember { listOf(0, 25, 45, 60, 75) }
    val backgroundDimLabels = remember { listOf("0%", "25%", "45%", "60%", "75%") }
    val backgroundBlurOptions = remember { listOf(0, 25, 50, 75, 100) }
    val backgroundBlurLabels = remember { listOf("0%", "25%", "50%", "75%", "100%") }

    SmallTitle(text = stringResource(Res.string.settings_background_title))
    SkipiSettingsSectionCard {
        SettingsSearchAnchor("settings_background_style") {
            SkipiDropdownPreference(
                title = stringResource(Res.string.settings_background_style),
                startAction = settingIcon(Icons.Rounded.Wallpaper),
                items = backgroundStyleOptions,
                selectedIndex = appState.backgroundStyle.coerceIn(0, backgroundStyleOptions.lastIndex),
                onSelectedIndexChange = { index ->
                    val newStyle = AppearanceSettingValues.normalizeBackgroundStyle(index)
                    updateAppState { it.copy(backgroundStyle = newStyle) }
                    if (newStyle == AppearanceSettingValues.BackgroundStylePhoto && !hasCustomBackgroundPhoto) {
                        onChooseBackgroundPhoto()
                    }
                },
            )
        }
        SkipiSettingsReveal(visible = appState.backgroundStyle == AppearanceSettingValues.BackgroundStylePhoto) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsSearchAnchor("settings_background_photo_pick") {
                    ArrowPreference(
                        title = stringResource(Res.string.settings_background_photo_pick),
                        startAction = settingIcon(Icons.Rounded.Image),
                        onClick = onChooseBackgroundPhoto,
                    )
                }
                SettingsSearchAnchor("settings_background_dim") {
                    SkipiDropdownPreference(
                        title = stringResource(Res.string.settings_background_dim),
                        startAction = settingIcon(Icons.Rounded.Contrast),
                        items = backgroundDimLabels,
                        selectedIndex = backgroundDimOptions.indexOf(appState.backgroundPhotoDimPercent).coerceIn(0, backgroundDimOptions.lastIndex),
                        onSelectedIndexChange = { index ->
                            updateAppState {
                                it.copy(backgroundPhotoDimPercent = backgroundDimOptions[index])
                            }
                        },
                    )
                }
                SettingsSearchAnchor("settings_background_photo_blur") {
                    SkipiDropdownPreference(
                        title = stringResource(Res.string.settings_background_photo_blur),
                        startAction = settingIcon(Icons.Rounded.BlurOn),
                        items = backgroundBlurLabels,
                        selectedIndex = backgroundBlurOptions.indexOf(appState.backgroundPhotoBlurPercent).coerceIn(0, backgroundBlurOptions.lastIndex),
                        onSelectedIndexChange = { index ->
                            updateAppState {
                                it.copy(backgroundPhotoBlurPercent = backgroundBlurOptions[index])
                            }
                        },
                    )
                }
                SkipiSettingsReveal(visible = hasCustomBackgroundPhoto) {
                    SettingsSearchAnchor("settings_background_photo_remove") {
                        ArrowPreference(
                            title = stringResource(Res.string.settings_background_photo_remove),
                            startAction = settingIcon(Icons.Rounded.HideImage),
                            onClick = {
                                onRemoveBackgroundPhoto()
                                updateAppState { it.copy(backgroundStyle = AppearanceSettingValues.BackgroundStyleClassic) }
                            },
                        )
                    }
                }
            }
        }
        if (capabilities.seasonalEvents) {
            SettingsSearchAnchor("settings_seasonal_events") {
                SwitchPreference(
                    title = stringResource(Res.string.settings_seasonal_events),
                    startAction = settingIcon(Icons.Rounded.AcUnit),
                    summary = stringResource(Res.string.settings_seasonal_events_summary),
                    checked = appState.enableSeasonalEvents,
                    onCheckedChange = { enabled ->
                        updateAppState { it.copy(enableSeasonalEvents = enabled) }
                    },
                )
            }
        }
    }
}

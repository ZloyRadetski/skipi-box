// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import app.skipi.ui.settings.search.SettingsSearchAnchor
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.Icons
import app.skipi.ui.resources.*
import app.skipi.ui.resources.Res
import app.skipi.ui.theme.SkipiTheme
import app.skipi.ui.theme.StatusColorDefaults
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import app.skipi.ui.theme.LocalAppColors

/** The custom colours, status colours, category icons and per-protocol colours. */
@Composable
internal fun AppearanceCustomColorsSection(
    state: AppearanceSettingsState,
    onSettingsChange: ((AppearanceSettingsState) -> AppearanceSettingsState) -> Unit,
    capabilities: AppearanceSettingsCapabilities,
    onColorsReset: (String) -> Unit,
    onPickColor: (AppearanceColorTarget) -> Unit,
) {
    val appState = state
    val updateAppState = onSettingsChange
    val isDark = LocalAppColors.current.isDark
    val isNamedThemeSelected = AppearanceSettingValues.isNamedColorTheme(appState.colorMode)

    val resetCompletedMessage = stringResource(Res.string.settings_colors_reset_completed)

    Column(modifier = Modifier.fillMaxWidth()) {
        SmallTitle(text = stringResource(Res.string.settings_custom_colors_title))
        SkipiSettingsSectionCard {
            SkipiSettingsReveal(visible = capabilities.dynamicColors && !isNamedThemeSelected) {
                // Only the system accent: no seed colour to choose. The seed index goes back to "system", which also
                // clears a colour that onboarding picked.
                SettingsSearchAnchor("settings_enable_material_you") {
                    SwitchPreference(
                        title = stringResource(Res.string.settings_enable_material_you),
                        startAction = settingIcon(Icons.Rounded.ColorLens),
                        summary = stringResource(Res.string.settings_enable_material_you_summary),
                        checked = appState.enableMaterialYou,
                        onCheckedChange = { enabled ->
                            updateAppState { it.copy(enableMaterialYou = enabled, seedIndex = if (enabled) 0 else it.seedIndex) }
                        },
                    )
                }
            }
            SkipiSettingsReveal(visible = appState.showsAccentPicker()) {
                SettingsSearchAnchor("settings_color_accent") {
                    SettingsColorItem(
                        title = stringResource(Res.string.settings_color_accent),
                        summary = stringResource(Res.string.settings_color_accent_summary),
                        color = appState.customAccentColor?.let { Color(it) } ?: SkipiTheme.colors.accent,
                        onClick = { onPickColor(AppearanceColorTarget.ACCENT) },
                    )
                }
            }
            SettingsSearchAnchor("settings_enable_custom_colors") {
                SwitchPreference(
                    title = stringResource(Res.string.settings_enable_custom_colors),
                    startAction = settingIcon(Icons.Rounded.Colorize),
                    summary = stringResource(Res.string.settings_enable_custom_colors_summary),
                    checked = appState.enableCustomColors,
                    onCheckedChange = { enabled ->
                        updateAppState { it.copy(enableCustomColors = enabled) }
                    },
                )
            }
            SkipiSettingsReveal(visible = appState.enableCustomColors) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsSearchAnchor("settings_color_background") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_background),
                            summary = stringResource(Res.string.settings_color_background_summary),
                            color = appState.customBackgroundColor?.let { Color(it) } ?: SkipiTheme.colors.background,
                            onClick = { onPickColor(AppearanceColorTarget.BACKGROUND) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_surface") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_surface),
                            summary = stringResource(Res.string.settings_color_surface_summary),
                            color = appState.customSurfaceColor?.let { Color(it) } ?: SkipiTheme.colors.surface,
                            onClick = { onPickColor(AppearanceColorTarget.SURFACE) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_surface_variant") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_surface_variant),
                            summary = stringResource(Res.string.settings_color_surface_variant_summary),
                            color = appState.customSurfaceVariantColor?.let { Color(it) } ?: SkipiTheme.colors.surfaceVariant,
                            onClick = { onPickColor(AppearanceColorTarget.SURFACE_VARIANT) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_text") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_text),
                            summary = stringResource(Res.string.settings_color_text_summary),
                            color = appState.customTextColor?.let { Color(it) } ?: SkipiTheme.colors.onSurface,
                            onClick = { onPickColor(AppearanceColorTarget.TEXT) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_text_secondary") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_text_secondary),
                            summary = stringResource(Res.string.settings_color_text_secondary_summary),
                            color = appState.customTextSecondaryColor?.let { Color(it) } ?: SkipiTheme.colors.onSurfaceVariant,
                            onClick = { onPickColor(AppearanceColorTarget.TEXT_SECONDARY) },
                        )
                    }
                }
            }
        }

        SkipiSettingsReveal(visible = appState.enableCustomColors) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SmallTitle(text = stringResource(Res.string.settings_custom_colors_status_title))
                SkipiSettingsSectionCard {
                    SettingsSearchAnchor("settings_color_status_running") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_status_running),
                            summary = stringResource(Res.string.settings_color_status_running_summary),
                            color = appState.customStatusRunningColor?.let { Color(it) } ?: StatusColorDefaults.statusRunning(isDark),
                            onClick = { onPickColor(AppearanceColorTarget.STATUS_RUNNING) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_status_stopped") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_status_stopped),
                            summary = stringResource(Res.string.settings_color_status_stopped_summary),
                            color = appState.customStatusStoppedColor?.let { Color(it) } ?: StatusColorDefaults.statusStopped(isDark),
                            onClick = { onPickColor(AppearanceColorTarget.STATUS_STOPPED) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_ping_fast") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_ping_fast),
                            summary = stringResource(Res.string.settings_color_ping_fast_summary),
                            color = appState.customPingFastColor?.let { Color(it) } ?: StatusColorDefaults.pingFast(isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PING_FAST) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_ping_medium") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_ping_medium),
                            summary = stringResource(Res.string.settings_color_ping_medium_summary),
                            color = appState.customPingMediumColor?.let { Color(it) } ?: StatusColorDefaults.pingMedium(isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PING_MEDIUM) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_ping_slow") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_ping_slow),
                            summary = stringResource(Res.string.settings_color_ping_slow_summary),
                            color = appState.customPingSlowColor?.let { Color(it) } ?: StatusColorDefaults.pingSlow(isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PING_SLOW) },
                        )
                    }
                }

                SmallTitle(text = stringResource(Res.string.settings_custom_colors_categories_title))
                SkipiSettingsSectionCard {
                    SettingsSearchAnchor("settings_color_icons") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_icons),
                            summary = stringResource(Res.string.settings_color_icons_summary),
                            color = shownIconColor(appState.customCategoryIconGlyphColor),
                            onClick = { onPickColor(AppearanceColorTarget.ICONS) },
                        )
                    }
                }

                SmallTitle(text = stringResource(Res.string.settings_custom_colors_protocols_title))
                SkipiSettingsSectionCard {
                    SettingsSearchAnchor("settings_color_protocol_vless") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_vless),
                            color = appearanceProtocolColor("vless", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_VLESS) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_protocol_vmess") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_vmess),
                            color = appearanceProtocolColor("vmess", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_VMESS) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_protocol_hysteria2") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_hysteria2),
                            color = appearanceProtocolColor("hysteria2", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_HYSTERIA2) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_protocol_trojan") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_trojan),
                            color = appearanceProtocolColor("trojan", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_TROJAN) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_protocol_shadowsocks") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_shadowsocks),
                            color = appearanceProtocolColor("shadowsocks", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_SHADOWSOCKS) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_protocol_wireguard") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_wireguard),
                            color = appearanceProtocolColor("wireguard", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_WIREGUARD) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_protocol_socks") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_socks),
                            color = appearanceProtocolColor("socks", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_SOCKS) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_protocol_http") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_http),
                            color = appearanceProtocolColor("http", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_HTTP) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_protocol_strategy") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_strategy),
                            color = appearanceProtocolColor("strategy", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_STRATEGY) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_protocol_chain") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_chain),
                            color = appearanceProtocolColor("chain", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_CHAIN) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_protocol_json") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_json),
                            color = appearanceProtocolColor("json", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_JSON) },
                        )
                    }
                    SettingsSearchAnchor("settings_color_protocol_masque") {
                        SettingsColorItem(
                            title = stringResource(Res.string.settings_color_protocol_masque),
                            color = appearanceProtocolColor("masque", appState, isDark),
                            onClick = { onPickColor(AppearanceColorTarget.PROTOCOL_MASQUE) },
                        )
                    }
                    SettingsSearchAnchor("settings_colors_reset") {
                        ArrowPreference(
                            title = stringResource(Res.string.settings_colors_reset),
                            startAction = settingIcon(Icons.Rounded.RestartAlt),
                            summary = stringResource(Res.string.settings_colors_reset_summary),
                            onClick = {
                                updateAppState { state ->
                                    state.copy(
                                        customAccentColor = null,
                                        customBackgroundColor = null,
                                        customSurfaceColor = null,
                                        customSurfaceVariantColor = null,
                                        customTextColor = null,
                                        customTextSecondaryColor = null,
                                        customStatusRunningColor = null,
                                        customStatusStoppedColor = null,
                                        customPingFastColor = null,
                                        customPingMediumColor = null,
                                        customPingSlowColor = null,
                                        customCategoryIconGlyphColor = null,
                                        customProtocolVlessColor = null,
                                        customProtocolVmessColor = null,
                                        customProtocolHysteria2Color = null,
                                        customProtocolTrojanColor = null,
                                        customProtocolShadowsocksColor = null,
                                        customProtocolWireguardColor = null,
                                        customProtocolSocksColor = null,
                                        customProtocolHttpColor = null,
                                        customProtocolStrategyColor = null,
                                        customProtocolChainColor = null,
                                        customProtocolJsonColor = null,
                                        customProtocolMasqueColor = null,
                                    )
                                }
                                onColorsReset(resetCompletedMessage)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The icon color a row or the picker shows: the picked one, else the theme's, else the text color icons fall back to. */
@Composable
internal fun shownIconColor(picked: Long?): Color =
    picked?.let { Color(it) } ?: SkipiTheme.colors.icon.takeIf { it.isSpecified } ?: SkipiTheme.colors.onSurface

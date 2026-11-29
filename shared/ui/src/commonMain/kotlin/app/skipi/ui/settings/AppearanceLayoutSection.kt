// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import app.skipi.ui.settings.search.SettingsSearchAnchor
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material.icons.rounded.Height
import androidx.compose.material.icons.rounded.Dock
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.Icons
import app.skipi.ui.resources.*
import app.skipi.ui.components.SkipiDropdownPreference
import app.skipi.ui.resources.Res
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.SwitchPreference

/** Navigation, Home layout and list options. */
@Composable
internal fun AppearanceLayoutSection(
    state: AppearanceSettingsState,
    onSettingsChange: ((AppearanceSettingsState) -> AppearanceSettingsState) -> Unit,
    capabilities: AppearanceSettingsCapabilities,
) {
    val appState = state
    val updateAppState = onSettingsChange

    val bottomBarSizeOptions = listOf(
        stringResource(Res.string.settings_bottom_bar_size_small),
        stringResource(Res.string.settings_bottom_bar_size_medium),
        stringResource(Res.string.settings_bottom_bar_size_large),
    )

    val classicButtonSizeOptions = listOf(
        stringResource(Res.string.settings_classic_button_size_small),
        stringResource(Res.string.settings_classic_button_size_medium),
        stringResource(Res.string.settings_classic_button_size_large),
        stringResource(Res.string.settings_classic_button_size_giant),
    )

    val connectionDisplayModeOptions = listOf(
        stringResource(Res.string.settings_connection_display_mode_compact),
        stringResource(Res.string.settings_connection_display_mode_classic),
        stringResource(Res.string.settings_connection_display_mode_legacy),
    )

    SmallTitle(text = stringResource(Res.string.settings_header_layout))
    SkipiSettingsSectionCard {
        if (capabilities.navigationStyle) {
            SettingsSearchAnchor("settings_navigation_style") {
                SkipiDropdownPreference(
                    title = stringResource(Res.string.settings_navigation_style),
                    startAction = settingIcon(Icons.Rounded.Dock),
                    summary = stringResource(Res.string.settings_navigation_style_summary),
                    items = listOf(
                        stringResource(Res.string.settings_navigation_style_bottom),
                        stringResource(Res.string.settings_navigation_style_sidebar),
                    ),
                    selectedIndex = appState.navigationStyle.coerceIn(0, 1),
                    onSelectedIndexChange = { style ->
                        updateAppState { it.copy(navigationStyle = style) }
                    },
                )
            }
        }
        if (capabilities.bottomBarSize && appState.navigationStyle == 0) {
            SettingsSearchAnchor("settings_bottom_bar_size") {
                SkipiDropdownPreference(
                    title = stringResource(Res.string.settings_bottom_bar_size),
                    startAction = settingIcon(Icons.Rounded.Height),
                    summary = stringResource(Res.string.settings_bottom_bar_size_summary),
                    items = bottomBarSizeOptions,
                    selectedIndex = appState.bottomBarSize,
                    onSelectedIndexChange = { size ->
                        updateAppState { it.copy(bottomBarSize = size) }
                    },
                )
            }
        }
        SettingsSearchAnchor("settings_connection_display_mode") {
            SkipiDropdownPreference(
                title = stringResource(Res.string.settings_connection_display_mode),
                startAction = settingIcon(Icons.Rounded.Dashboard),
                summary = stringResource(Res.string.settings_connection_display_mode_summary),
                items = connectionDisplayModeOptions,
                selectedIndex = appState.connectionDisplayMode.coerceIn(0, connectionDisplayModeOptions.lastIndex),
                onSelectedIndexChange = { index ->
                    val mode = when (index) {
                        0 -> AppearanceSettingValues.ConnectionDisplayModeCompact
                        2 -> AppearanceSettingValues.ConnectionDisplayModeLegacy
                        else -> AppearanceSettingValues.ConnectionDisplayModeClassic
                    }
                    updateAppState { it.copy(connectionDisplayMode = mode) }
                },
            )
        }
        SkipiSettingsReveal(visible = appState.connectionDisplayMode != AppearanceSettingValues.ConnectionDisplayModeCompact) {
            Column {
                // The size applies to the classic widget only; the legacy card has a fixed layout.
                SkipiSettingsReveal(visible = appState.connectionDisplayMode == AppearanceSettingValues.ConnectionDisplayModeClassic) {
                    SettingsSearchAnchor("settings_classic_button_size") {
                        SkipiDropdownPreference(
                            title = stringResource(Res.string.settings_classic_button_size),
                            startAction = settingIcon(Icons.Rounded.SmartButton),
                            summary = stringResource(Res.string.settings_classic_button_size_summary),
                            items = classicButtonSizeOptions,
                            selectedIndex = appState.classicButtonSize.coerceIn(0, classicButtonSizeOptions.lastIndex),
                            onSelectedIndexChange = { size ->
                                updateAppState { it.copy(classicButtonSize = size) }
                            },
                        )
                    }
                }
                if (capabilities.floatingPowerButton) {
                    SettingsSearchAnchor("settings_classic_show_floating_power_button") {
                        SwitchPreference(
                            title = stringResource(Res.string.settings_classic_show_floating_power_button),
                            startAction = settingIcon(Icons.Rounded.PowerSettingsNew),
                            summary = stringResource(Res.string.settings_classic_show_floating_power_button_summary),
                            checked = appState.classicShowFloatingPowerButton,
                            onCheckedChange = { enabled ->
                                updateAppState { it.copy(classicShowFloatingPowerButton = enabled) }
                            },
                        )
                    }
                }
            }
        }
        SettingsSearchAnchor("settings_pin_connection_panel") {
            SwitchPreference(
                title = stringResource(Res.string.settings_pin_connection_panel),
                startAction = settingIcon(Icons.Rounded.PushPin),
                summary = stringResource(Res.string.settings_pin_connection_panel_summary),
                checked = appState.pinConnectionPanelOnHome,
                onCheckedChange = { enabled ->
                    updateAppState { it.copy(pinConnectionPanelOnHome = enabled) }
                },
            )
        }
        if (capabilities.subscriptionSwipe) {
            SettingsSearchAnchor("settings_enable_subscription_swipe") {
                SwitchPreference(
                    title = stringResource(Res.string.settings_enable_subscription_swipe),
                    startAction = settingIcon(Icons.Rounded.Swipe),
                    summary = stringResource(Res.string.settings_enable_subscription_swipe_summary),
                    checked = appState.enableSubscriptionSwipe,
                    onCheckedChange = { enabled ->
                        updateAppState { it.copy(enableSubscriptionSwipe = enabled) }
                    },
                )
            }
        }
        SettingsSearchAnchor("settings_tunnel_memory_show_on_home") {
            SwitchPreference(
                title = stringResource(Res.string.settings_tunnel_memory_show_on_home),
                startAction = settingIcon(Icons.Rounded.Memory),
                summary = stringResource(Res.string.settings_tunnel_memory_show_on_home_summary),
                checked = appState.showTunnelMemoryOnHome,
                onCheckedChange = { enabled ->
                    updateAppState { it.copy(showTunnelMemoryOnHome = enabled) }
                },
            )
        }
        SettingsSearchAnchor("settings_tunnel_ip_show_on_home") {
            SwitchPreference(
                title = stringResource(Res.string.settings_tunnel_ip_show_on_home),
                startAction = settingIcon(Icons.Rounded.Language),
                summary = stringResource(Res.string.settings_tunnel_ip_show_on_home_summary),
                checked = appState.showTunnelIpOnHome,
                onCheckedChange = { enabled ->
                    updateAppState { it.copy(showTunnelIpOnHome = enabled) }
                },
            )
        }
        SkipiSettingsReveal(visible = appState.showTunnelIpOnHome) {
            SettingsSearchAnchor("settings_tunnel_ip_mask_on_home") {
                SwitchPreference(
                    title = stringResource(Res.string.settings_tunnel_ip_mask_on_home),
                    startAction = settingIcon(Icons.Rounded.VisibilityOff),
                    summary = stringResource(Res.string.settings_tunnel_ip_mask_on_home_summary),
                    checked = appState.maskTunnelIpOnHome,
                    onCheckedChange = { enabled ->
                        updateAppState { it.copy(maskTunnelIpOnHome = enabled) }
                    },
                )
            }
        }
        if (capabilities.connectionLog) {
            SettingsSearchAnchor("settings_connection_log_show_on_home") {
                SwitchPreference(
                    title = stringResource(Res.string.settings_connection_log_show_on_home),
                    startAction = settingIcon(Icons.Rounded.Article),
                    summary = stringResource(Res.string.settings_connection_log_show_on_home_summary),
                    checked = appState.showConnectionLogOnHome,
                    onCheckedChange = { enabled ->
                        updateAppState { it.copy(showConnectionLogOnHome = enabled) }
                    },
                )
            }
        }
        SettingsSearchAnchor("settings_enable_all_proxy_group") {
            SwitchPreference(
                title = stringResource(Res.string.settings_enable_all_proxy_group),
                startAction = settingIcon(Icons.Rounded.AllInclusive),
                summary = stringResource(Res.string.settings_enable_all_proxy_group_summary),
                checked = appState.enableAllProxyGroup,
                onCheckedChange = { enabled -> updateAppState { it.copy(enableAllProxyGroup = enabled) } },
            )
        }
        SettingsSearchAnchor("settings_show_server_search") {
            SwitchPreference(
                title = stringResource(Res.string.settings_show_server_search),
                startAction = settingIcon(Icons.Rounded.Search),
                summary = stringResource(Res.string.settings_show_server_search_summary),
                checked = appState.showServerSearch,
                onCheckedChange = { enabled -> updateAppState { it.copy(showServerSearch = enabled) } },
            )
        }
    }
}

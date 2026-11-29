// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import app.skipi.ui.resources.*
import app.skipi.ui.components.ColorPickerDialog
import app.skipi.ui.resources.Res
import app.skipi.ui.theme.SkipiTheme
import app.skipi.ui.theme.StatusColorDefaults
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.skipi.ui.theme.LocalAppColors

/** The colour picker for the colour the user chose to edit; nothing is shown while [target] is null. */
@Composable
internal fun AppearanceColorPickerDialog(
    target: AppearanceColorTarget?,
    state: AppearanceSettingsState,
    onSettingsChange: ((AppearanceSettingsState) -> AppearanceSettingsState) -> Unit,
    onDismiss: () -> Unit,
) {
    val appState = state
    val updateAppState = onSettingsChange
    val isDark = LocalAppColors.current.isDark
    val pickerTarget = target ?: return

        val dialogTitle = when (pickerTarget) {
            AppearanceColorTarget.ACCENT -> stringResource(Res.string.settings_color_accent)
            AppearanceColorTarget.BACKGROUND -> stringResource(Res.string.settings_color_background)
            AppearanceColorTarget.SURFACE -> stringResource(Res.string.settings_color_surface)
            AppearanceColorTarget.SURFACE_VARIANT -> stringResource(Res.string.settings_color_surface_variant)
            AppearanceColorTarget.TEXT -> stringResource(Res.string.settings_color_text)
            AppearanceColorTarget.TEXT_SECONDARY -> stringResource(Res.string.settings_color_text_secondary)
            AppearanceColorTarget.STATUS_RUNNING -> stringResource(Res.string.settings_color_status_running)
            AppearanceColorTarget.STATUS_STOPPED -> stringResource(Res.string.settings_color_status_stopped)
            AppearanceColorTarget.PING_FAST -> stringResource(Res.string.settings_color_ping_fast)
            AppearanceColorTarget.PING_MEDIUM -> stringResource(Res.string.settings_color_ping_medium)
            AppearanceColorTarget.PING_SLOW -> stringResource(Res.string.settings_color_ping_slow)
            AppearanceColorTarget.ICONS -> stringResource(Res.string.settings_color_icons)
            AppearanceColorTarget.PROTOCOL_VLESS -> stringResource(Res.string.settings_color_protocol_vless)
            AppearanceColorTarget.PROTOCOL_VMESS -> stringResource(Res.string.settings_color_protocol_vmess)
            AppearanceColorTarget.PROTOCOL_HYSTERIA2 -> stringResource(Res.string.settings_color_protocol_hysteria2)
            AppearanceColorTarget.PROTOCOL_TROJAN -> stringResource(Res.string.settings_color_protocol_trojan)
            AppearanceColorTarget.PROTOCOL_SHADOWSOCKS -> stringResource(Res.string.settings_color_protocol_shadowsocks)
            AppearanceColorTarget.PROTOCOL_WIREGUARD -> stringResource(Res.string.settings_color_protocol_wireguard)
            AppearanceColorTarget.PROTOCOL_SOCKS -> stringResource(Res.string.settings_color_protocol_socks)
            AppearanceColorTarget.PROTOCOL_HTTP -> stringResource(Res.string.settings_color_protocol_http)
            AppearanceColorTarget.PROTOCOL_STRATEGY -> stringResource(Res.string.settings_color_protocol_strategy)
            AppearanceColorTarget.PROTOCOL_CHAIN -> stringResource(Res.string.settings_color_protocol_chain)
            AppearanceColorTarget.PROTOCOL_JSON -> stringResource(Res.string.settings_color_protocol_json)
            AppearanceColorTarget.PROTOCOL_MASQUE -> stringResource(Res.string.settings_color_protocol_masque)
        }
        val initialColor = when (pickerTarget) {
            AppearanceColorTarget.ACCENT -> appState.customAccentColor?.let { Color(it) } ?: SkipiTheme.colors.accent
            AppearanceColorTarget.BACKGROUND -> appState.customBackgroundColor?.let { Color(it) } ?: SkipiTheme.colors.background
            AppearanceColorTarget.SURFACE -> appState.customSurfaceColor?.let { Color(it) } ?: SkipiTheme.colors.surface
            AppearanceColorTarget.SURFACE_VARIANT -> appState.customSurfaceVariantColor?.let { Color(it) } ?: SkipiTheme.colors.surfaceVariant
            AppearanceColorTarget.TEXT -> appState.customTextColor?.let { Color(it) } ?: SkipiTheme.colors.onSurface
            AppearanceColorTarget.TEXT_SECONDARY -> appState.customTextSecondaryColor?.let { Color(it) } ?: SkipiTheme.colors.onSurfaceVariant
            AppearanceColorTarget.STATUS_RUNNING -> appState.customStatusRunningColor?.let { Color(it) } ?: StatusColorDefaults.statusRunning(isDark)
            AppearanceColorTarget.STATUS_STOPPED -> appState.customStatusStoppedColor?.let { Color(it) } ?: StatusColorDefaults.statusStopped(isDark)
            AppearanceColorTarget.PING_FAST -> appState.customPingFastColor?.let { Color(it) } ?: StatusColorDefaults.pingFast(isDark)
            AppearanceColorTarget.PING_MEDIUM -> appState.customPingMediumColor?.let { Color(it) } ?: StatusColorDefaults.pingMedium(isDark)
            AppearanceColorTarget.PING_SLOW -> appState.customPingSlowColor?.let { Color(it) } ?: StatusColorDefaults.pingSlow(isDark)
            AppearanceColorTarget.ICONS -> shownIconColor(appState.customCategoryIconGlyphColor)
            AppearanceColorTarget.PROTOCOL_VLESS -> appearanceProtocolColor("vless", appState, isDark)
            AppearanceColorTarget.PROTOCOL_VMESS -> appearanceProtocolColor("vmess", appState, isDark)
            AppearanceColorTarget.PROTOCOL_HYSTERIA2 -> appearanceProtocolColor("hysteria2", appState, isDark)
            AppearanceColorTarget.PROTOCOL_TROJAN -> appearanceProtocolColor("trojan", appState, isDark)
            AppearanceColorTarget.PROTOCOL_SHADOWSOCKS -> appearanceProtocolColor("shadowsocks", appState, isDark)
            AppearanceColorTarget.PROTOCOL_WIREGUARD -> appearanceProtocolColor("wireguard", appState, isDark)
            AppearanceColorTarget.PROTOCOL_SOCKS -> appearanceProtocolColor("socks", appState, isDark)
            AppearanceColorTarget.PROTOCOL_HTTP -> appearanceProtocolColor("http", appState, isDark)
            AppearanceColorTarget.PROTOCOL_STRATEGY -> appearanceProtocolColor("strategy", appState, isDark)
            AppearanceColorTarget.PROTOCOL_CHAIN -> appearanceProtocolColor("chain", appState, isDark)
            AppearanceColorTarget.PROTOCOL_JSON -> appearanceProtocolColor("json", appState, isDark)
            AppearanceColorTarget.PROTOCOL_MASQUE -> appearanceProtocolColor("masque", appState, isDark)
        }
        ColorPickerDialog(
            show = true,
            title = dialogTitle,
            initialColor = initialColor,
            onDismissRequest = onDismiss,
            onColorSelected = { selectedColor ->
                val colorLong = selectedColor.toArgb().toLong() and 0xFFFFFFFFL
                updateAppState { state ->
                    when (pickerTarget) {
                        AppearanceColorTarget.ACCENT -> state.copy(customAccentColor = colorLong)
                        AppearanceColorTarget.BACKGROUND -> state.copy(customBackgroundColor = colorLong)
                        AppearanceColorTarget.SURFACE -> state.copy(customSurfaceColor = colorLong)
                        AppearanceColorTarget.SURFACE_VARIANT -> state.copy(customSurfaceVariantColor = colorLong)
                        AppearanceColorTarget.TEXT -> state.copy(customTextColor = colorLong)
                        AppearanceColorTarget.TEXT_SECONDARY -> state.copy(customTextSecondaryColor = colorLong)
                        AppearanceColorTarget.STATUS_RUNNING -> state.copy(customStatusRunningColor = colorLong)
                        AppearanceColorTarget.STATUS_STOPPED -> state.copy(customStatusStoppedColor = colorLong)
                        AppearanceColorTarget.PING_FAST -> state.copy(customPingFastColor = colorLong)
                        AppearanceColorTarget.PING_MEDIUM -> state.copy(customPingMediumColor = colorLong)
                        AppearanceColorTarget.PING_SLOW -> state.copy(customPingSlowColor = colorLong)
                        AppearanceColorTarget.ICONS -> state.copy(customCategoryIconGlyphColor = colorLong)
                        AppearanceColorTarget.PROTOCOL_VLESS -> state.copy(customProtocolVlessColor = colorLong)
                        AppearanceColorTarget.PROTOCOL_VMESS -> state.copy(customProtocolVmessColor = colorLong)
                        AppearanceColorTarget.PROTOCOL_HYSTERIA2 -> state.copy(customProtocolHysteria2Color = colorLong)
                        AppearanceColorTarget.PROTOCOL_TROJAN -> state.copy(customProtocolTrojanColor = colorLong)
                        AppearanceColorTarget.PROTOCOL_SHADOWSOCKS -> state.copy(customProtocolShadowsocksColor = colorLong)
                        AppearanceColorTarget.PROTOCOL_WIREGUARD -> state.copy(customProtocolWireguardColor = colorLong)
                        AppearanceColorTarget.PROTOCOL_SOCKS -> state.copy(customProtocolSocksColor = colorLong)
                        AppearanceColorTarget.PROTOCOL_HTTP -> state.copy(customProtocolHttpColor = colorLong)
                        AppearanceColorTarget.PROTOCOL_STRATEGY -> state.copy(customProtocolStrategyColor = colorLong)
                        AppearanceColorTarget.PROTOCOL_CHAIN -> state.copy(customProtocolChainColor = colorLong)
                        AppearanceColorTarget.PROTOCOL_JSON -> state.copy(customProtocolJsonColor = colorLong)
                        AppearanceColorTarget.PROTOCOL_MASQUE -> state.copy(customProtocolMasqueColor = colorLong)
                    }
                }
            },
        )
}

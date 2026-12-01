// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.settings.search.SettingsSearchAnchor
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.configs_local_dns
import app.skipi.ui.resources.configs_local_dns_summary
import app.skipi.ui.resources.desktop_settings_vpn_saved
import app.skipi.ui.resources.desktop_vpn_autostart_failed
import app.skipi.ui.resources.desktop_vpn_elevation_required
import app.skipi.ui.resources.settings_launch_on_login_summary
import app.skipi.ui.resources.settings_launch_on_login_title
import app.skipi.ui.resources.settings_tun_mode_summary
import app.skipi.ui.resources.settings_tun_mode_title
import app.skipi.ui.resources.settings_tun_mode_unavailable
import app.skipi.ui.settings.SkipiHostSwitchSection
import app.skipi.ui.settings.SkipiVpnSettingsScreen
import app.skipi.ui.settings.TunSettingsBottomSheet
import app.skipi.ui.settings.VpnSettingsState
import app.skipi.ui.settings.rememberVpnSettingsLabels
import app.skipi.ui.settings.tunSettingsSummary
import org.jetbrains.compose.resources.stringResource

private data class TunDraft(
    val mtu: String,
    val vpnDns: String,
    val ipv4Cidr: String,
    val ipv6Cidr: String,
    val tcpKeepAlive: String,
    val tcpUserTimeout: String,
)

private fun DesktopAppSettings.toTunDraft() =
    TunDraft(tunMtu, tunVpnDns, tunIpv4Cidr, tunIpv6Cidr, tunTcpKeepAliveInterval, tunTcpUserTimeout)

/**
 * Desktop host of the shared "VPN service and TUN" page. [tunUnavailableReason] is null when this
 * machine can run TUN mode; otherwise the mode switch stays off and says why.
 */
/** What turning the TUN switch does: save the setting, or first restart the app with administrator rights. */
internal enum class TunSwitchChange { Save, RequestElevation }

internal fun tunSwitchChange(enabled: Boolean, needsElevation: Boolean): TunSwitchChange =
    if (enabled && needsElevation) TunSwitchChange.RequestElevation else TunSwitchChange.Save

/** A missing elevation is something the switch can fix, so it is not a dead switch. */
internal fun tunSwitchEnabled(available: Boolean, enabled: Boolean, needsElevation: Boolean): Boolean =
    available || enabled || needsElevation

/**
 * A saved TUN setting stays on screen when the only thing missing is administrator rights: they are
 * asked for at the next start, and showing the switch off would read as the setting having been lost.
 */
internal fun tunSwitchChecked(available: Boolean, enabled: Boolean, needsElevation: Boolean = false): Boolean =
    enabled && (available || needsElevation)

@Composable
internal fun DesktopVpnSettings(
    settings: DesktopAppSettings,
    tunUnavailableReason: String?,
    tunNeedsElevation: Boolean = false,
    onRequestTunElevation: () -> Unit = {},
    onBack: () -> Unit,
    onPersist: (DesktopAppSettings, String) -> Unit,
    /** Shows something the user has to know, such as a failed autostart registration. */
    onMessage: (String) -> Unit,
    onApplyLaunchOnLogin: (Boolean) -> Result<Unit>,
    onOpenNetworkAutomation: () -> Unit,
    contentPadding: PaddingValues,
    /** "Local VPN DNS" of the active profile, which replaces the application's; null without a profile. */
    profileLocalDns: Boolean? = null,
) {
    var showTunSheet by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(settings.toTunDraft()) }
    val saved = desktopText(Res.string.desktop_settings_vpn_saved)
    val tunAvailable = tunUnavailableReason == null
    val labels = rememberVpnSettingsLabels().let { shared ->
        shared.copy(
            autoConnectOnBootTitle = stringResource(Res.string.settings_launch_on_login_title),
            autoConnectOnBootSummary = stringResource(Res.string.settings_launch_on_login_summary),
        )
    }
    val tunModeSummary = if (tunAvailable) {
        stringResource(Res.string.settings_tun_mode_summary)
    } else if (tunNeedsElevation) {
        desktopText(Res.string.desktop_vpn_elevation_required)
    } else {
        stringResource(Res.string.settings_tun_mode_unavailable, tunUnavailableReason.orEmpty())
    }
    val state = VpnSettingsState(
        tunSummary = tunSettingsSummary(
            mtu = settings.tunMtu,
            vpnDns = settings.tunVpnDns,
            ipv4Cidr = settings.tunIpv4Cidr,
            ipv6Cidr = settings.tunIpv6Cidr,
            showVpnDns = false,
        ),
        hevTunEnabled = true,
        strictFullTunnelEnabled = settings.enableStrictFullTunnel,
        autoConnectOnAppOpen = settings.autoConnectOnAppOpen,
        autoConnectOnBoot = settings.launchOnLogin,
        killSwitchEnabled = false,
        batteryOptimizationUnrestricted = true,
        wakeLockEnabled = false,
        seamlessNetworkSwitchingEnabled = false,
    )

    SkipiVpnSettingsScreen(
        state = state,
        labels = labels,
        padding = contentPadding,
        isWideScreen = true,
        onBack = onBack,
        onOpenTunSettings = {
            draft = settings.toTunDraft()
            showTunSheet = true
        },
        onHevTunChange = {},
        onStrictFullTunnelChange = { enabled -> onPersist(settings.copy(enableStrictFullTunnel = enabled), saved) },
        onAutoConnectOnOpenChange = { enabled -> onPersist(settings.copy(autoConnectOnAppOpen = enabled), saved) },
        onAutoConnectOnBootChange = { enabled ->
            // Registering the autostart starts up to three system programs; never wait for them on the UI thread.
            scope.launch {
                withContext(Dispatchers.IO) { onApplyLaunchOnLogin(enabled) }.fold(
                    onSuccess = { onPersist(settings.copy(launchOnLogin = enabled), saved) },
                    onFailure = { error ->
                        onMessage(desktopText(Res.string.desktop_vpn_autostart_failed, error.message.orEmpty()))
                    },
                )
            }
        },
        onKillSwitchChange = {},
        onBatteryOptimizationChange = {},
        onWakeLockChange = {},
        onSeamlessSwitchingChange = {},
        onOpenSystemVpnSettings = {},
        onOpenNetworkAutomation = onOpenNetworkAutomation,
        capabilities = desktopVpnSettingsCapabilities(),
        autoConnectOnBootIsLaunchOnLogin = true,
        hostContent = {
            val tunModeTitle = stringResource(Res.string.settings_tun_mode_title)
            SettingsSearchAnchor("settings_tun_mode_title") {
                SkipiHostSwitchSection(
                    sectionTitle = tunModeTitle,
                    title = tunModeTitle,
                    icon = Icons.Rounded.SettingsEthernet,
                    summary = tunModeSummary,
                    checked = tunSwitchChecked(tunAvailable, settings.enableTunMode, tunNeedsElevation),
                    enabled = tunSwitchEnabled(tunAvailable, settings.enableTunMode, tunNeedsElevation),
                    onCheckedChange = { enabled ->
                        when (tunSwitchChange(enabled, tunNeedsElevation)) {
                            TunSwitchChange.RequestElevation -> onRequestTunElevation()
                            TunSwitchChange.Save -> onPersist(settings.copy(enableTunMode = enabled), saved)
                        }
                    },
                )
            }
            // Only TUN mode routes the system's DNS, so the switch follows the TUN one.
            val localDnsTitle = stringResource(Res.string.configs_local_dns)
            SettingsSearchAnchor("configs_local_dns") {
                SkipiHostSwitchSection(
                    sectionTitle = localDnsTitle,
                    title = localDnsTitle,
                    icon = Icons.Rounded.Dns,
                    summary = stringResource(Res.string.configs_local_dns_summary),
                    checked = desktopLocalDnsSwitch(settings, profileLocalDns).checked,
                    enabled = desktopLocalDnsSwitch(settings, profileLocalDns).editable &&
                        tunSwitchChecked(tunAvailable, settings.enableTunMode, tunNeedsElevation),
                    onCheckedChange = { enabled -> onPersist(settings.copy(enableVpnLocalDns = enabled), saved) },
                )
            }
        },
    )
    TunSettingsBottomSheet(
        show = showTunSheet,
        mtu = draft.mtu,
        vpnDns = draft.vpnDns,
        ipv4Cidr = draft.ipv4Cidr,
        ipv6Cidr = draft.ipv6Cidr,
        tcpKeepAliveInterval = draft.tcpKeepAlive,
        tcpUserTimeout = draft.tcpUserTimeout,
        showVpnDns = false,
        onMtuChange = { draft = draft.copy(mtu = it) },
        onVpnDnsChange = { draft = draft.copy(vpnDns = it) },
        onIpv4CidrChange = { draft = draft.copy(ipv4Cidr = it) },
        onIpv6CidrChange = { draft = draft.copy(ipv6Cidr = it) },
        onTcpKeepAliveIntervalChange = { draft = draft.copy(tcpKeepAlive = it) },
        onTcpUserTimeoutChange = { draft = draft.copy(tcpUserTimeout = it) },
        onDismissRequest = { showTunSheet = false },
        onSave = { mtu, vpnDns, ipv4Cidr, ipv6Cidr, tcpKeepAlive, tcpUserTimeout ->
            onPersist(
                settings.copy(
                    tunMtu = mtu,
                    tunVpnDns = vpnDns,
                    tunIpv4Cidr = ipv4Cidr,
                    tunIpv6Cidr = ipv6Cidr,
                    tunTcpKeepAliveInterval = tcpKeepAlive,
                    tunTcpUserTimeout = tcpUserTimeout,
                ),
                saved,
            )
            showTunSheet = false
        },
    )
}

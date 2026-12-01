// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.AppState
import engine.network.NetworkDefaults
import engine.proxy.LocalProxyLoopbackAddress
import engine.vpn.TunInterfacePlan
import engine.vpn.toTunInterfacePlan
import app.skipi.ui.settings.VpnSettingsCapabilities
import app.skipi.app.model.RoutingConfigRecord
import engine.vpn.strictFullTunnelRouting
import platform.LocalProxyXrayConfigFactory
import platform.LocalProxyXrayConfigOptions

/** The shared Android TUN plan for the TUN values stored in Desktop settings. */
internal fun DesktopAppSettings.tunInterfacePlan(
    enableIpv6: Boolean = false,
    tunVpnDns: String = this.tunVpnDns,
): TunInterfacePlan = AppState(
    tunMtu = tunMtu,
    tunIpv4Cidr = tunIpv4Cidr,
    tunIpv6Cidr = tunIpv6Cidr,
    tunVpnDns = tunVpnDns,
    enableIpv6 = enableIpv6,
).toTunInterfacePlan()

/**
 * The interface plan of a start: the MTU and addresses are the TUN settings'; whether the tunnel
 * carries IPv6 is the active profile's `ipv6`, the same value its generated Xray config is built
 * with, so the interface and the proxy core agree. Without a profile IPv6 stays off.
 *
 * The system resolves through the tunnel only when [coreAnswersDns]: the TUN DNS is the profile's,
 * as in the Xray config that answers it. Otherwise the plan has no DNS and the system keeps its own.
 */
internal fun desktopTunInterfacePlan(
    settings: DesktopAppSettings,
    configLibrary: DesktopConfigLibrary,
    coreAnswersDns: Boolean = true,
    macInterfaces: (() -> List<String>)? = macInterfaceListerOrNull(),
): TunInterfacePlan {
    val profileRuntime = configLibrary.activeProfileRuntime()
    val plan = settings.tunInterfacePlan(
        enableIpv6 = profileRuntime?.plan?.enableIpv6 ?: false,
        tunVpnDns = profileRuntime.tunVpnDnsOr(settings.tunVpnDns),
    ).let { plan -> if (coreAnswersDns) plan else plan.copy(dnsServers = emptyList()) }
    // macOS names its tunnel interfaces utunN and hev opens one of them, so the name is a free number.
    return if (macInterfaces == null) plan else plan.copy(name = pickMacTunInterfaceName(macInterfaces()))
}

/**
 * The interface plan of one connect, resolved once: on macOS the free utunN is looked up by listing the interfaces,
 * and once Core has brought its utunN up a later look-up would call that one taken and pick the next number, so the
 * steps of a connect would disagree about the interface. Only the DNS part depends on the caller.
 */
internal class DesktopPinnedTunPlan(
    private val settings: DesktopAppSettings,
    private val configLibrary: DesktopConfigLibrary,
    private val macInterfaces: (() -> List<String>)? = macInterfaceListerOrNull(),
) {
    private val base: TunInterfacePlan by lazy {
        desktopTunInterfacePlan(settings, configLibrary, coreAnswersDns = true, macInterfaces = macInterfaces)
    }

    fun plan(coreAnswersDns: Boolean = true): TunInterfacePlan =
        if (coreAnswersDns) base else base.copy(dnsServers = emptyList())
}

private fun macInterfaceListerOrNull(): (() -> List<String>)? =
    if (System.getProperty("os.name").orEmpty().contains("mac", ignoreCase = true)) ::macInterfaceNames else null

/**
 * Whether a start resolves through the tunnel: TUN mode with "Local VPN DNS" on. The active profile
 * decides it, as on Android; the application's switch applies only without a profile.
 */
internal fun desktopAnswersTunDns(settings: DesktopAppSettings, configLibrary: DesktopConfigLibrary): Boolean =
    settings.enableTunMode &&
        desktopLocalDnsSwitch(settings, configLibrary.activeProfileLocalDns()).checked

/** "Local VPN DNS" of the active profile; null without one. */
internal fun DesktopConfigLibrary.activeProfileLocalDns(): Boolean? =
    activeProfileRuntime()?.settings?.enableVpnLocalDns

/** The application's switch as shown: while a profile is active it shows the profile's value and is locked. */
internal data class DesktopLocalDnsSwitch(val checked: Boolean, val editable: Boolean)

internal fun desktopLocalDnsSwitch(settings: DesktopAppSettings, profileLocalDns: Boolean?) = DesktopLocalDnsSwitch(
    checked = profileLocalDns ?: settings.enableVpnLocalDns,
    editable = profileLocalDns == null,
)

/** The inbound whose port-53 traffic Core's DNS answers in TUN mode: hev's SOCKS one, as on Android with hev. */
internal fun desktopTunDnsHijackInboundTags(answerTunDns: Boolean): List<String> =
    if (answerTunDns) listOf(LocalProxyXrayConfigFactory.SocksInboundTag) else emptyList()

/**
 * hev forwards the tunnel's traffic to the SOCKS inbound of the Core session that is running, with
 * the credentials that session was started with. A wildcard listen address is reached over loopback.
 */
internal fun desktopTunStartRequest(
    plan: TunInterfacePlan,
    options: LocalProxyXrayConfigOptions,
    logPath: String,
): DesktopTunStartRequest = DesktopTunStartRequest(
    plan = plan,
    socksAddress = if (options.listenAddress == NetworkDefaults.IPV4_ANY_ADDRESS) {
        LocalProxyLoopbackAddress
    } else {
        options.listenAddress
    },
    socksPort = options.socksPort,
    socksUsername = options.username,
    socksPassword = options.password,
    logPath = logPath,
)

/**
 * Desktop runs hev only, has its own HTTP inbound and reaches the system through the network
 * manager, so the Android rows for those, the kill switch and the battery/wake-lock stability
 * settings are not shown. "On boot" is the Desktop start at login.
 */
internal fun desktopVpnSettingsCapabilities() = VpnSettingsCapabilities(
    hevTun = false,
    strictFullTunnel = true,
    autoConnectOnBoot = true,
    killSwitch = false,
    systemVpnSettings = false,
    batteryOptimization = false,
    wakeLock = false,
    seamlessSwitching = false,
)

/**
 * Android's "Reset VPN settings" for the fields Desktop has: tunnel, local proxy, sniffing, Mux and
 * Fragment defaults. Proxy credentials stay so external clients are not silently broken.
 */
internal fun DesktopAppSettings.withVpnSettingsReset(): DesktopAppSettings {
    val defaults = DesktopAppSettings()
    return copy(
        enableTunMode = defaults.enableTunMode,
        tunMtu = defaults.tunMtu,
        tunIpv4Cidr = defaults.tunIpv4Cidr,
        tunIpv6Cidr = defaults.tunIpv6Cidr,
        tunVpnDns = defaults.tunVpnDns,
        enableVpnLocalDns = defaults.enableVpnLocalDns,
        tunTcpKeepAliveInterval = defaults.tunTcpKeepAliveInterval,
        tunTcpUserTimeout = defaults.tunTcpUserTimeout,
        enableStrictFullTunnel = defaults.enableStrictFullTunnel,
        localProxyPort = defaults.localProxyPort,
        localProxyPortRaw = defaults.localProxyPortRaw,
        enableDynamicLocalProxyPort = defaults.enableDynamicLocalProxyPort,
        localProxyListenAddress = defaults.localProxyListenAddress,
        enableLocalProxyAuth = defaults.enableLocalProxyAuth,
        localProxyAuthMode = defaults.localProxyAuthMode,
        enableLocalHttpProxy = defaults.enableLocalHttpProxy,
        localHttpProxyPort = defaults.localHttpProxyPort,
        enableLocalHttpProxyAuth = defaults.enableLocalHttpProxyAuth,
        localHttpProxyAuthMode = defaults.localHttpProxyAuthMode,
        enableSniffing = defaults.enableSniffing,
        enableSniffingRouteOnly = defaults.enableSniffingRouteOnly,
        enableMux = defaults.enableMux,
        muxConcurrency = defaults.muxConcurrency,
        muxXudpConcurrency = defaults.muxXudpConcurrency,
        muxXudpProxyUdp443 = defaults.muxXudpProxyUdp443,
        enableFragment = defaults.enableFragment,
        fragmentPackets = defaults.fragmentPackets,
        fragmentLength = defaults.fragmentLength,
        fragmentInterval = defaults.fragmentInterval,
    )
}

/** Android's strict full tunnel for the global routing Desktop stores; the stored record stays as it is. */
internal fun RoutingConfigRecord.withStrictFullTunnelApplied(): RoutingConfigRecord {
    val routing = strictFullTunnelRouting(defaultOutboundTag, rules)
    return copy(defaultOutboundTag = routing.defaultOutboundTag, rules = routing.rules)
}

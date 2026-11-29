// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.settings

import app.AppState
import app.skipi.app.settings.SettingsValues
import app.skipi.app.settings.TunSettingsDraft as SharedTunSettingsDraft
import app.skipi.app.settings.toTunSettingsDraft

internal typealias TunSettingsDraft = SharedTunSettingsDraft

private fun AppState.toSettingsValues() = SettingsValues(
    tunMtu = tunMtu,
    tunVpnDns = tunVpnDns,
    tunIpv4Cidr = tunIpv4Cidr,
    tunIpv6Cidr = tunIpv6Cidr,
    tunTcpKeepAliveInterval = tunTcpKeepAliveInterval,
    tunTcpUserTimeout = tunTcpUserTimeout,
    localProxyPort = localProxyPort,
    dynamicLocalProxyPort = enableDynamicLocalProxyPort,
    localProxyListenAllInterfaces = localProxyListenAllInterfaces,
    localProxyAuth = enableLocalProxyAuth,
    localProxyUsername = localProxyUsername,
    localProxyPassword = localProxyPassword,
    enableVpnLocalDns = enableVpnLocalDns,
    enableFakeDns = enableFakeDns,
    enableResolveProxyServerDomain = enableResolveProxyServerDomain,
    proxyDns = proxyDns,
    directDns = directDns,
    directDnsDomains = directDnsDomains,
    enableDirectDnsForProxyServerDomains = enableDirectDnsForProxyServerDomains,
    dnsHosts = dnsHosts,
    enableMux = enableMux,
    muxConcurrency = muxConcurrency,
    muxXudpConcurrency = muxXudpConcurrency,
    muxXudpProxyUdp443 = muxXudpProxyUdp443,
    enableFragment = enableFragment,
    fragmentPackets = fragmentPackets,
    fragmentLength = fragmentLength,
    fragmentInterval = fragmentInterval,
    subscriptionPingUrl = subscriptionPingUrl,
    subscriptionPingTimeoutMillis = subscriptionPingTimeoutMillis,
    serviceControl = serviceControl,
)

internal fun AppState.toTunSettingsDraft() = toSettingsValues().toTunSettingsDraft()

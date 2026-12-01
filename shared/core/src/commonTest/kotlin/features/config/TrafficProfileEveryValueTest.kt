// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import app.AppState
import app.withActiveTrafficConfigApplied
import kotlin.test.Test
import kotlin.test.assertEquals

/** Every value of a traffic profile survives its document and reaches the state a VPN start runs on. */
class TrafficProfileEveryValueTest {
    /** Each value differs from its default, so a dropped one cannot pass by falling back. */
    private val settings = TrafficConfigAndroidSettings(
        enableSniffing = false,
        enableSniffingRouteOnly = false,
        enableMux = true,
        muxConcurrency = "4",
        muxXudpConcurrency = "12",
        muxXudpProxyUdp443 = 2,
        enableFragment = true,
        fragmentPackets = "1-3",
        fragmentLength = "10-20",
        fragmentInterval = "5-6",
        enableVpnLocalDns = false,
        enableFakeDns = true,
        enableResolveProxyServerDomain = false,
        enableDirectDnsForProxyServerDomains = false,
        tunVpnDns = "9.9.9.9",
        proxyDns = listOf("https://9.9.9.9/dns-query"),
        directDns = listOf("https://223.5.5.5/dns-query"),
        directDnsDomains = listOf("domain:corp.example.com", "geosite:private"),
        dnsHosts = listOf("my.example.com:203.0.113.5"),
        routeDomainStrategy = 2,
        fakeDnsIpPool = "198.19.0.0/16",
        fakeDnsPoolSize = 777,
    )

    private val profile = TrafficConfigState(
        id = 5,
        name = "Every value",
        rawConfig = "[General]\n\n[Rule]\nFINAL,PROXY\n",
        sourceUrl = "https://example.com/profile.conf",
        updateLocked = true,
        autoUpdate = true,
        updateInterval = "6",
        proxyAppListMode = SkipiPerAppModeWhitelist,
        proxyAppListSelectedApps = listOf("com.example.one", "com.example.two"),
        androidSettings = settings,
        networkActivation = TrafficConfigNetworkActivation(
            enabled = true,
            transport = TrafficConfigNetworkTransportCellular,
        ),
        resourceSettings = TrafficConfigResourceSettings(
            source = 1,
            customGeoIpUrl = "https://example.com/geoip.dat",
            customGeoSiteUrl = "https://example.com/geosite.dat",
            customGeoIpOnlyCnPrivateUrl = "https://example.com/geoip-cn.dat",
            customDirectCidrIpv4Url = "https://example.com/ipv4.txt",
            customDirectCidrIpv6Url = "https://example.com/ipv6.txt",
            customFiles = listOf(TrafficConfigCustomResourceFile(3, "extra file.dat", "https://example.com/a,b.dat")),
            nextCustomFileId = 4,
            userAgent = "Agent/1",
            autoUpdate = false,
            updateInterval = "48",
        ),
    )

    private fun reread(state: TrafficConfigState): TrafficConfigState =
        TrafficConfigState(id = state.id, name = "other", rawConfig = state.withSkipiSettingsInRawConfig().rawConfig)
            .withSkipiSettingsReadFromRawConfig()

    @Test
    fun everyValueSurvivesTheProfileDocument() {
        val read = reread(profile)

        assertEquals(profile.copy(rawConfig = read.rawConfig), read)
    }

    @Test
    fun aVpnStartRunsOnEveryValueOfTheActiveProfile() {
        val stored = profile.withSkipiSettingsInRawConfig()

        val applied = AppState(trafficConfigs = listOf(stored), activeTrafficConfigId = stored.id)
            .withActiveTrafficConfigApplied()

        assertEquals(
            settings,
            TrafficConfigAndroidSettings(
                enableSniffing = applied.enableSniffing,
                enableSniffingRouteOnly = applied.enableSniffingRouteOnly,
                enableMux = applied.enableMux,
                muxConcurrency = applied.muxConcurrency,
                muxXudpConcurrency = applied.muxXudpConcurrency,
                muxXudpProxyUdp443 = applied.muxXudpProxyUdp443,
                enableFragment = applied.enableFragment,
                fragmentPackets = applied.fragmentPackets,
                fragmentLength = applied.fragmentLength,
                fragmentInterval = applied.fragmentInterval,
                enableVpnLocalDns = applied.enableVpnLocalDns,
                enableFakeDns = applied.enableFakeDns,
                enableResolveProxyServerDomain = applied.enableResolveProxyServerDomain,
                enableDirectDnsForProxyServerDomains = applied.enableDirectDnsForProxyServerDomains,
                tunVpnDns = applied.tunVpnDns,
                proxyDns = applied.proxyDns,
                directDns = applied.directDns,
                directDnsDomains = applied.directDnsDomains,
                dnsHosts = applied.dnsHosts,
                routeDomainStrategy = applied.routeDomainStrategy,
                fakeDnsIpPool = applied.fakeDnsIpPool,
                fakeDnsPoolSize = applied.fakeDnsPoolSize,
            ),
        )
        assertEquals(profile.proxyAppListMode, applied.proxyAppListMode)
        assertEquals(profile.proxyAppListSelectedApps, applied.proxyAppListSelectedApps)
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app

import app.modes.AppIconDefault
import app.skipi.app.settings.generateRandomProxyCredential
import app.modes.BackgroundStyleClassic
import app.modes.BottomBarSizeLarge
import app.modes.ClassicButtonSizeMedium
import app.modes.ColorModeSystem
import app.modes.FontFamilyModeUnbounded
import app.modes.FontSizeModeSmall
import app.modes.FontWeightModeDefault
import app.modes.LanguageModeSystem
import app.modes.ConnectionDisplayModeClassic
import app.modes.ProxyAppListModeGlobal
import app.modes.ProxyServerListSortDefault
import app.modes.RunModeVpnService
import app.modes.SubscriptionPingModeHttp
import app.modes.SubscriptionPingModeTcp
import engine.hevtun.DefaultHevSocks5TunnelTcpReadWriteTimeoutMillis
import engine.vpn.VpnDefaults
import engine.network.NetworkDefaults
import platform.LocalProxyAuthMode
import engine.xray.DefaultDirectDnsDomains
import engine.xray.DefaultFragmentInterval
import engine.xray.DefaultFragmentLength
import engine.xray.XrayFakeDnsIpv4OnlyPoolSize
import engine.xray.XrayFakeDnsIpv4Pool
import features.networkautomation.model.NetworkAutomationRule
import engine.xray.DefaultFragmentPackets
import engine.xray.DefaultMuxConcurrency
import engine.xray.DefaultMuxUdp443Mode
import engine.xray.DefaultMuxXudpConcurrency
import features.resources.ResourceFileSourceLoyalsoldierGithub
import features.resources.ResourceFileLoyalsoldierGeoIpUrl
import features.resources.ResourceFileLoyalsoldierGeoSiteUrl
import features.resources.ResourceFileDirectCidrIpv4Url
import features.resources.ResourceFileDirectCidrIpv6Url
import features.resources.ResourceFileV2FlyGeoIpOnlyCnPrivateUrl
import features.subscription.DefaultSubscriptionUserAgent
import features.subscription.DefaultSubscriptionUserAgents
import features.routing.model.RouteRule
import features.config.DefaultTrafficConfigs
import features.config.TrafficConfigState
import features.config.ShadowrocketPolicyGroup
import features.config.withSkipiSettingsInRawConfig
import features.settings.servicecontrol.ServiceControlSettings
import features.subscription.SubscriptionExpiryReminder
import features.subscription.DefaultSubscriptionExpiryReminders
import features.config.TrafficConfigCustomResourceFile

data class AppState(
    val appIcon: Int = AppIconDefault,
    val colorMode: Int = ColorModeSystem,
    val languageMode: Int = LanguageModeSystem,
    val fontFamilyMode: Int = FontFamilyModeUnbounded,
    val fontSizeMode: Int = FontSizeModeSmall,
    val fontWeightMode: Int = FontWeightModeDefault,
    val enableMaterialYou: Boolean = false,
    val seedIndex: Int = 0,
    val customMaterialYouSeed: Long? = null,
    val enableCustomColors: Boolean = false,
    val customAccentColor: Long? = null,
    val customBackgroundColor: Long? = null,
    val customSurfaceColor: Long? = null,
    val customSurfaceVariantColor: Long? = null,
    val customTextColor: Long? = null,
    val customTextSecondaryColor: Long? = null,
    val customStatusRunningColor: Long? = null,
    val customStatusStoppedColor: Long? = null,
    val customPingFastColor: Long? = null,
    val customPingMediumColor: Long? = null,
    val customPingSlowColor: Long? = null,
    val customCategoryIconColor: Long? = null,
    val customCategoryIconGlyphColor: Long? = null,
    val customProtocolVlessColor: Long? = null,
    val customProtocolVmessColor: Long? = null,
    val customProtocolHysteria2Color: Long? = null,
    val customProtocolTrojanColor: Long? = null,
    val customProtocolShadowsocksColor: Long? = null,
    val customProtocolWireguardColor: Long? = null,
    val customProtocolSocksColor: Long? = null,
    val customProtocolHttpColor: Long? = null,
    val customProtocolStrategyColor: Long? = null,
    val customProtocolChainColor: Long? = null,
    val customProtocolJsonColor: Long? = null,
    val customProtocolMasqueColor: Long? = null,

    val subscriptionGroups: List<SubscriptionGroupState> = DefaultSubscriptionGroups,
    val nextSubscriptionGroupId: Int = 4,
    val enableAllProxyGroup: Boolean = false,
    val enableDeletionConfirmation: Boolean = true,
    val connectionDisplayMode: Int = ConnectionDisplayModeClassic,
    /** Keep the connection panel fixed while switching subscription pages. */
    val pinConnectionPanelOnHome: Boolean = false,
    /** Allow switching subscription tabs via horizontal swipe gestures on home pager. */
    val enableSubscriptionSwipe: Boolean = true,
    val classicShowFloatingPowerButton: Boolean = false,
    val floatingButtonX: Float = app.modes.FloatingButtonDefaultFraction,
    val floatingButtonY: Float = app.modes.FloatingButtonDefaultFraction,
    val backgroundStyle: Int = BackgroundStyleClassic,
    val backgroundPhotoDimPercent: Int = 45,
    val backgroundPhotoBlurPercent: Int = 0,
    val bottomBarSize: Int = BottomBarSizeLarge,
    /** Size of the connection button in the classic Home view; medium by default. */
    val classicButtonSize: Int = ClassicButtonSizeMedium,
    /** Decorate the app during a seasonal event, such as the New Year. */
    val enableSeasonalEvents: Boolean = true,
    /** The user's saved colour themes, one theme code per line (see features.config.CustomThemeLibrary). */
    val customThemes: String = "",
    val enableHaptics: Boolean = true,
    val hasCompletedOnboarding: Boolean = false,

    val runMode: Int = RunModeVpnService,
    val enableResolveProxyServerDomain: Boolean = true,

    val enableVpnLocalDns: Boolean = true,
    val localProxyPort: String = VpnDefaults.LOCAL_PROXY_PORT.toString(),
    val enableDynamicLocalProxyPort: Boolean = false,
    val localProxyListenAllInterfaces: Boolean = false,
    val enableLocalProxyAuth: Boolean = true,
    val localProxyUsername: String = generateRandomProxyCredential(),
    val localProxyPassword: String = generateRandomProxyCredential(),
    /** SOCKS auth mode while [enableLocalProxyAuth] is on; the switch itself is the "Off" mode. */
    val localProxyAuthMode: LocalProxyAuthMode = LocalProxyAuthMode.Auto,
    /** The one HTTP proxy switch: the inbound, which Android's VPN also advertises as its system proxy, and Desktop's system proxy needs. */
    val enableLocalHttpProxy: Boolean = false,
    val localHttpProxyPort: String = VpnDefaults.LOCAL_HTTP_PROXY_PORT.toString(),
    val enableLocalHttpProxyAuth: Boolean = false,
    val localHttpProxyAuthMode: LocalProxyAuthMode = LocalProxyAuthMode.Auto,
    val localHttpProxyUsername: String = generateRandomProxyCredential(),
    val localHttpProxyPassword: String = generateRandomProxyCredential(),
    /** Legacy: an older version had a second switch for the VPN's HTTP proxy. It is still read, so that choice keeps the inbound on. */
    val enableVpnAppendHttpProxy: Boolean = false,
    val enableVpnHevTun: Boolean = true,
    val enableKillSwitch: Boolean = false,
    /** Applies a strict policy at tunnel start without rewriting the stored profile. */
    val enableStrictFullTunnel: Boolean = false,
    val tunMtu: String = VpnDefaults.MTU.toString(),
    val tunVpnDns: String = VpnDefaults.IPV4_DNS,
    val tunIpv4Cidr: String = VpnDefaults.IPV4_CIDR,
    val tunIpv6Cidr: String = VpnDefaults.IPV6_CIDR,
    val enableWakeLock: Boolean = false,
    val enableSeamlessNetworkSwitching: Boolean = true,
    val enableNetworkAutomation: Boolean = false,
    val enableOnDemandVpn: Boolean = false,
    val networkAutomationRules: List<NetworkAutomationRule> = emptyList(),
    val tunTcpKeepAliveInterval: String = VpnDefaults.TCP_KEEP_ALIVE_INTERVAL,
    val tunTcpUserTimeout: String = VpnDefaults.TCP_USER_TIMEOUT,

    val proxyServers: List<ProxyServerState> = emptyList(),
    val nextProxyServerId: Int = 10,
    val selectedProxyServerId: Int = 1,
    /** Servers kept at the top of their lists. */
    val pinnedProxyServerIds: Set<Int> = emptySet(),
    val proxyServerListSort: Int = ProxyServerListSortDefault,
    val subscriptionPingMode: Int = SubscriptionPingModeHttp,
    val subscriptionPingUrl: String = NetworkDefaults.CONNECTIVITY_CHECK_URL,
    val subscriptionPingTimeoutMillis: String = "5000",
    val subscriptionPingConcurrency: Int = 8,
    /** User-Agent presets offered when a subscription is fetched. */
    val subscriptionUserAgents: List<String> = DefaultSubscriptionUserAgents,
    /** Sends the app-scoped subscription identifier and basic Android metadata. */
    val enableSubscriptionDeviceHeaders: Boolean = true,
    val subscriptionFetchTimeoutSeconds: Int = 10,
    val enableSubscriptionExpiryNotifications: Boolean = true,
    val subscriptionExpiryReminders: List<SubscriptionExpiryReminder> = DefaultSubscriptionExpiryReminders,
    val proxyRunning: Boolean = false,

    val trafficConfigs: List<TrafficConfigState> = DefaultTrafficConfigs.map { config ->
        config.copy(
            resourceSettings = config.resourceSettings.copy(userAgent = DefaultSubscriptionUserAgent),
        ).withSkipiSettingsInRawConfig()
    },
    val nextTrafficConfigId: Int = 2,
    val activeTrafficConfigId: Int = DefaultTrafficConfigs.first().id,
    /** Transient routing aliases parsed from the active Shadowrocket [Proxy Group] section. */
    val shadowrocketPolicyGroups: List<ShadowrocketPolicyGroup> = emptyList(),

    val routeDomainStrategy: Int = 0,
    val defaultRouteOutboundTag: String = DefaultRouteOutboundTag,
    val routeRules: List<RouteRule> = DefaultRouteRules,
    val nextRouteRuleId: Int = 10,

    val coreLogLevel: Int = 3,
    val enableAccessLog: Boolean = false,
    val logRetentionDays: Int = 7,
    /** Link merging: Core spreads its connections over the networks the phone is connected to. */
    val multilink: features.multilink.MultilinkSettings = features.multilink.MultilinkSettings(),
    val resourceFileSource: Int = ResourceFileSourceLoyalsoldierGithub,
    val customResourceFileGeoIpUrl: String = ResourceFileLoyalsoldierGeoIpUrl,
    val customResourceFileGeoSiteUrl: String = ResourceFileLoyalsoldierGeoSiteUrl,
    val customResourceFileGeoIpOnlyCnPrivateUrl: String = ResourceFileV2FlyGeoIpOnlyCnPrivateUrl,
    val customResourceFileDirectCidrIpv4Url: String = ResourceFileDirectCidrIpv4Url,
    val customResourceFileDirectCidrIpv6Url: String = ResourceFileDirectCidrIpv6Url,
    val customResourceFiles: List<TrafficConfigCustomResourceFile> = emptyList(),
    val nextCustomResourceFileId: Int = 1,
    val resourceFileUserAgent: String = DefaultSubscriptionUserAgent,
    val enableSniffing: Boolean = true,
    val enableSniffingRouteOnly: Boolean = true,

    val enableMux: Boolean = false,
    val muxConcurrency: String = DefaultMuxConcurrency,
    val muxXudpConcurrency: String = DefaultMuxXudpConcurrency,
    val muxXudpProxyUdp443: Int = DefaultMuxUdp443Mode,

    val enableFragment: Boolean = false,
    val fragmentPackets: String = DefaultFragmentPackets,
    val fragmentLength: String = DefaultFragmentLength,
    val fragmentInterval: String = DefaultFragmentInterval,

    val enableTrafficStatsNotification: Boolean = true,
    /** How often the persistent traffic notification refreshes while it is enabled. */
    val trafficStatsNotificationRefreshIntervalSeconds: Int = DefaultTrafficStatsNotificationRefreshIntervalSeconds,
    /** Show system notifications while geo/resource files are being updated. */
    val enableResourceFileNotifications: Boolean = false,
    val showServerSearch: Boolean = false,
    /** Show the current VPN-core memory footprint above the server search field. */
    val showTunnelMemoryOnHome: Boolean = false,
    /** Show the tunnel's public IP and country in the Home connection panel. */
    val showTunnelIpOnHome: Boolean = true,
    val maskTunnelIpOnHome: Boolean = false,
    val enableBroadcastControl: Boolean = false,
    val enableIpv6: Boolean = false,
    val enableIpv6Prefer: Boolean = false,
    val enableFakeDns: Boolean = false,
    val fakeDnsIpPool: String = XrayFakeDnsIpv4Pool,
    val fakeDnsPoolSize: Int = XrayFakeDnsIpv4OnlyPoolSize,
    val hevTcpReadWriteTimeoutMillis: Int = DefaultHevSocks5TunnelTcpReadWriteTimeoutMillis,
    val proxyDns: List<String> = VpnDefaults.PROXY_DNS_SERVERS,
    val directDns: List<String> = VpnDefaults.DIRECT_DNS_SERVERS,
    val directDnsDomains: List<String> = DefaultDirectDnsDomains,
    val enableDirectDnsForProxyServerDomains: Boolean = true,
    val dnsHosts: List<String> = emptyList(),

    val serviceControl: ServiceControlSettings = ServiceControlSettings(),

    val proxyAppListMode: Int = ProxyAppListModeGlobal,
    val proxyAppListSelectedApps: List<String> = emptyList(),

    val autoCheckAppUpdates: Boolean = true,
    /** Legacy key name retained for preference compatibility; it now means auto-download on Wi-Fi while charging. */
    val autoInstallAppUpdatesAtNight: Boolean = true,
    /** Which GitHub releases the update check follows; changing it goes through [withAppUpdateChannel]. */
    val appUpdateChannel: features.updater.AppUpdateChannel = features.updater.AppUpdateChannel.Stable,
    /** Whether update checks and downloads use the running tunnel; off sends them past it (Android). */
    val updateAppViaProxy: Boolean = true,
    val availableAppUpdate: features.updater.AppUpdateInfo? = null,
    val dismissedUpdateVersion: String = "",
    val appUpdateDownloadStatus: features.updater.AppUpdateDownloadStatus = features.updater.AppUpdateDownloadStatus.IDLE,
    val appUpdateDownloadedBytes: Long = 0L,
    val appUpdateTotalBytes: Long = 0L,
    val appUpdateApkFilePath: String? = null,
    val appUpdateDownloadError: String? = null,
    val appUpdateDownloadIsAutomatic: Boolean = false,

    val autoConnectOnBoot: Boolean = false,
    val autoConnectOnAppOpen: Boolean = false,
    val unappliedRoutingRules: List<String> = emptyList(),
)

val AppState.effectiveLocalDnsEnabled: Boolean
    get() = enableVpnLocalDns

val AppState.effectiveFakeDnsEnabled: Boolean
    get() = effectiveLocalDnsEnabled && enableFakeDns

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.model

import features.subscription.SubscriptionSectionEdits
import features.multilink.MultilinkSettings
import features.updater.AppUpdateChannel
import features.networkautomation.model.NetworkAutomationRule
import features.config.SkipiPerAppSettings
import features.config.parseSkipiPerAppSettings
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.ProxyServerInfo
import features.subscription.SubscriptionExpiryReminder
import platform.LocalProxyAuthMode
import features.subscription.SubscriptionMetadata

/**
 * Persisted appearance choices.  A tunnel lifecycle flag deliberately does
 * not belong here; it is supplied by [app.skipi.app.runtime.AppRuntimeState].
 */
data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColors: Boolean = true,
    val amoledBlack: Boolean = false,
    /** Stable shared key for a named theme; retained across host-specific theme enums. */
    val themeVariant: String? = null,
    val seedIndex: Int = 0,
    val customMaterialYouSeed: Long? = null,
    val customColorsEnabled: Boolean = false,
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
    val fontFamilyMode: Int? = null,
    val fontSizeMode: Int? = null,
    val fontWeightMode: Int? = null,
    val backgroundStyle: Int? = null,
    val backgroundPhotoDimPercent: Int? = null,
    val backgroundPhotoBlurPercent: Int? = null,
    val bottomBarSize: Int? = null,
    /** Classic Home connection button size: 0 small .. 3 giant. Null preserves the host default. */
    val classicButtonSize: Int? = null,
    /** Seasonal decorations, such as the New Year garland and snow. */
    val seasonalEvents: Boolean = true,
    /** The saved colour themes, one theme code per line. */
    val customThemes: String = "",
)

enum class ThemeMode {
    System,
    Light,
    Dark,
    Named,
}

/** User choices which survive process recreation and are safe to serialize. */
data class ProxySelectionSettings(
    val selectedServerId: Int? = null,
    val selectedGroupId: Int? = null,
)

data class TrafficSelectionSettings(
    val activeConfigId: Int? = null,
)

/** Root persisted state shared by Android and Desktop storage adapters. */
data class PersistedSettings(
    val appearance: AppearanceSettings = AppearanceSettings(),
    val home: HomeDisplaySettings = HomeDisplaySettings(),
    val proxy: ProxySelectionSettings = ProxySelectionSettings(),
    val traffic: TrafficSelectionSettings = TrafficSelectionSettings(),
    val application: ApplicationPreferences = ApplicationPreferences(),
    /** Null lets older host settings keep their existing local proxy defaults. */
    val localProxy: LocalProxyPreferences? = null,
    /** Null lets older host settings keep their existing subscription defaults. */
    val subscriptions: SubscriptionPreferences? = null,
    /** The sections below are null in records written before they existed; the host then keeps its own values. */
    val vpn: VpnPreferences? = null,
    val networkAutomation: NetworkAutomationPreferences? = null,
    val engine: CoreEnginePreferences? = null,
    val logs: LogPreferences? = null,
    val multilink: MultilinkSettings? = null,
    val updates: AppUpdatePreferences? = null,
)

/** User-controlled Home presentation choices shared by the Android and Desktop UIs. */
data class HomeDisplaySettings(
    /** Existing app values: 0 = compact, 1 = classic. Null preserves a host default. */
    val connectionDisplayMode: Int? = null,
    val pinConnectionPanel: Boolean = false,
    val subscriptionSwipeEnabled: Boolean = true,
    val showFloatingPowerButton: Boolean = false,
    /** Saved place of the floating button, see ProxyHomeButtonPosition; null preserves the host's current value. */
    val floatingButtonX: Float? = null,
    val floatingButtonY: Float? = null,
    val confirmDeletion: Boolean = true,
    val showServerSearch: Boolean = false,
    /** Raw Android numeric setting; null preserves the host's current value. */
    val proxyServerListSort: Int? = null,
    val enableAllProxyGroup: Boolean? = null,
    val showTunnelMemoryOnHome: Boolean? = null,
    val showTunnelIpOnHome: Boolean? = null,
    val maskTunnelIpOnHome: Boolean? = null,
)

/** Small set of portable preferences; platform-owned settings stay in host extensions. */
data class ApplicationPreferences(
    val languageTag: String? = null,
    val hapticsEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val autoCheckAppUpdates: Boolean = true,
    val autoConnectOnAppOpen: Boolean = false,
    /** Whether other programs may control the app; null preserves the host's current value. */
    val externalControlEnabled: Boolean? = null,
)

/** Where app updates come from. The nullable choices exist on Android only. */
data class AppUpdatePreferences(
    val channel: AppUpdateChannel,
    val autoInstallAtNight: Boolean? = null,
    val viaProxy: Boolean? = null,
)

/** Tunnel settings, in the raw text form both clients store. */
data class VpnPreferences(
    val strictFullTunnel: Boolean,
    val localDns: Boolean,
    val mtu: String,
    val dns: String,
    val ipv4Cidr: String,
    val ipv6Cidr: String,
    val tcpKeepAliveInterval: String,
    val tcpUserTimeout: String,
)

data class NetworkAutomationPreferences(
    val enabled: Boolean,
    val onDemandVpn: Boolean,
    val rules: List<NetworkAutomationRule>,
)

/** Sniffing, multiplexing and fragmenting of the core's outbound traffic. */
data class CoreEnginePreferences(
    val sniffing: Boolean,
    val sniffingRouteOnly: Boolean,
    val mux: Boolean,
    val muxConcurrency: String,
    val muxXudpConcurrency: String,
    val muxXudpProxyUdp443: Int,
    val fragment: Boolean,
    val fragmentPackets: String,
    val fragmentLength: String,
    val fragmentInterval: String,
)

/** [coreLogLevel] is the index Android stores: 0 debug, 1 info, 2 warning, 3 error, 4 none. */
data class LogPreferences(
    val coreLogLevel: Int,
    val accessLogEnabled: Boolean,
    val retentionDays: Int,
)

/** Local SOCKS listener preferences in the same raw form used by Android storage. */
data class LocalProxyPreferences(
    val port: String,
    val dynamicPort: Boolean,
    val listenAllInterfaces: Boolean,
    val authenticationEnabled: Boolean,
    val username: String,
    val password: String,
    /** Absent in records written before the HTTP inbound existed; the state keeps its own values then. */
    val authMode: LocalProxyAuthMode? = null,
    val httpEnabled: Boolean? = null,
    val httpPort: String? = null,
    val httpAuthenticationEnabled: Boolean? = null,
    val httpAuthMode: LocalProxyAuthMode? = null,
    val httpUsername: String? = null,
    val httpPassword: String? = null,
)

/** Subscription tester, fetch, identity, and expiry preferences from Android settings. */
data class SubscriptionPreferences(
    val pingMode: Int,
    val pingUrl: String,
    val pingTimeoutMillis: String,
    val pingConcurrency: Int,
    val userAgents: List<String>,
    val deviceHeadersEnabled: Boolean,
    val fetchTimeoutSeconds: Int,
    val expiryNotificationsEnabled: Boolean,
    val expiryReminders: List<SubscriptionExpiryReminder>,
)

/**
 * A stable application identity around the mutable core proxy model.
 *
 * Existing core proxy implementations are intentionally reused instead of
 * being duplicated in the application module.  Repository implementations
 * should replace a record with a new value when editing a server; they must
 * not mutate a record while it is being emitted from a StateFlow.
 */
data class ProxyServerRecord(
    val id: Int,
    val server: ProxyServer<*>,
    /** Null means the host's default/manual group; adapters map it to their existing format. */
    val sourceSubscriptionId: Int? = null,
    val enabled: Boolean = true,
) {
    val info: ProxyServerInfo get() = server.getInfo()
}

/** Subscription data that is independent of Room, JSON, or platform I/O. */
data class SubscriptionRecord(
    val id: Int,
    val title: String,
    val url: String,
    val userAgent: String,
    val updateInterval: String,
    val hwid: String,
    /** "" follows the global device-headers setting; "on"/"off" override it for this subscription. */
    val deviceHeaders: String = "",
    val ageSecretKey: String,
    val updateViaProxy: Boolean,
    val autoOverrideRules: Boolean,
    val enabled: Boolean = true,
    val builtIn: Boolean,
    val metadata: SubscriptionMetadata? = null,
    val lastUpdatedAtMillis: Long? = null,
    val notifyOnExpiry: Boolean,
    val customExpiryReminders: List<SubscriptionExpiryReminder>?,
    /** The user's changes to the provider's sections; the provider's own are in [metadata]. */
    val sectionEdits: SubscriptionSectionEdits = SubscriptionSectionEdits(),
)

/**
 * Portable traffic configuration envelope.  The raw document remains intact
 * so platform adapters can preserve fields unknown to this layer.
 */
data class TrafficConfigRecord(
    val id: Int,
    val name: String,
    val rawDocument: String,
    val sourceUrl: String? = null,
    val enabled: Boolean = true,
    val locked: Boolean = false,
) {
    val perAppSettings: SkipiPerAppSettings
        get() = rawDocument.parseSkipiPerAppSettings()
}

/** Persisted routing configuration shared by platform adapters. */
data class RoutingConfigRecord(
    val domainStrategy: Int = 0,
    val defaultOutboundTag: String = features.routing.model.DefaultRouteOutboundTag,
    val rules: List<features.routing.model.RouteRule> = emptyList(),
)

/** Resource definitions only. File presence, update progress, and paths belong to runtime/adapters. */
data class ResourceCatalogRecord(
    val sourceId: String = "default",
    val userAgent: String? = null,
    val customResources: List<ResourceDefinition> = emptyList(),
)

data class ResourceDefinition(
    val id: Int,
    val name: String,
    val url: String,
)

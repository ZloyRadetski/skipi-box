// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.multilink.MultilinkSettings
import features.subscription.DefaultSubscriptionUserAgents
import features.subscription.normalizeSkipiUserAgents
import features.networkautomation.model.NetworkAutomationRule
import engine.xray.DefaultFragmentInterval
import engine.xray.DefaultFragmentLength
import engine.xray.DefaultFragmentPackets
import engine.xray.DefaultMuxConcurrency
import engine.xray.DefaultMuxUdp443Mode
import engine.xray.DefaultMuxXudpConcurrency
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.app.home.toAndroidValue
import app.modes.SubscriptionPingModeHttp
import app.skipi.app.settings.isValidTunIpv4Cidr
import app.skipi.app.settings.isValidTunIpv6Cidr
import app.skipi.app.settings.isValidTunMtu
import app.skipi.app.settings.isValidTunTcpKeepAliveInterval
import app.skipi.app.settings.isValidTunTcpUserTimeout
import app.skipi.app.settings.isValidTunVpnDns
import engine.network.NetworkDefaults
import engine.vpn.VpnDefaults
import features.subscription.SubscriptionExpiryReminder
import features.updater.AppUpdateChannel
import app.modes.BottomBarSizeLarge
import app.modes.FontFamilyModeUnbounded
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import platform.LocalProxyAuthMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import features.routing.model.DefaultRouteOutboundTag
import features.routing.model.RouteRule
import platform.DefaultLocalHttpProxyPort
import platform.DefaultLocalSocksPort
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

@Serializable
/** Enum names are persisted in settings.json; keep existing values stable. */
enum class DesktopThemeMode { Dark, Amoled, Light, Aurora, Sakura, Forest, Sunset, System }

/** Portable desktop equivalents of the Android settings that affect SKIPI's desktop adapters. */
@Serializable
data class DesktopAppSettings(
    val localProxyPort: Int = DefaultLocalSocksPort,
    /** Raw text retained for settings UI round-trip; null denotes a legacy numeric-only value. */
    val localProxyPortRaw: String? = null,
    val localHttpProxyPort: Int = DefaultLocalHttpProxyPort,
    val useWindowsSystemProxy: Boolean = isDesktopSystemProxySupported(),
    /** Enables OS system proxy (gsettings/KDE on Linux, WinINet on Windows). */
    val useSystemProxy: Boolean = useWindowsSystemProxy,
    val localProxyListenAddress: String = "127.0.0.1",
    val enableDynamicLocalProxyPort: Boolean = false,
    /** The legacy Desktop listener did not authenticate; keep that default for old settings files. */
    val enableLocalProxyAuth: Boolean = false,
    val localProxyUsername: String = "",
    val localProxyPassword: String = "",
    /** SOCKS auth mode while [enableLocalProxyAuth] is on; the switch itself is the "Off" mode. */
    val localProxyAuthMode: LocalProxyAuthMode = LocalProxyAuthMode.Auto,
    /** The HTTP inbound: the system proxy uses it, and so can any HTTP client or a LAN device. */
    val enableLocalHttpProxy: Boolean = useSystemProxy,
    val enableLocalHttpProxyAuth: Boolean = false,
    val localHttpProxyAuthMode: LocalProxyAuthMode = LocalProxyAuthMode.Auto,
    val localHttpProxyUsername: String = "",
    val localHttpProxyPassword: String = "",
    val coreLogLevel: String = "error",
    val subscriptionFetchTimeoutSeconds: Int = 10,
    val subscriptionPingMode: Int = SubscriptionPingModeHttp,
    val subscriptionPingUrl: String = NetworkDefaults.CONNECTIVITY_CHECK_URL,
    val subscriptionPingTimeoutMillis: String = "5000",
    val subscriptionPingConcurrency: Int = 8,
    val subscriptionUserAgents: List<String> = DefaultSubscriptionUserAgents,
    val enableSubscriptionExpiryNotifications: Boolean = false,
    val subscriptionExpiryReminders: List<SubscriptionExpiryReminder> = emptyList(),
    val themeMode: DesktopThemeMode = DesktopThemeMode.System,
    val compactHome: Boolean = false,
    val showTunnelMemory: Boolean = false,
    val showTunnelIp: Boolean = true,
    /** Desktop-only, like the TUN switch: not part of the Android-shaped backup. */
    val showConnectionLog: Boolean = true,
    /** 0 the floating bar at the bottom (as on phones), 1 the sidebar, which is the Desktop default. */
    val navigationStyle: Int = 1,
    /** The sidebar shows only its icons. */
    val sidebarCollapsed: Boolean = false,
    /** How much wider than its base the Home's left column is, in dp, as the user dragged its divider. */
    val homeLeftColumnExtraDp: Float = 0f,
    val maskTunnelIp: Boolean = false,
    val pinConnectionPanelOnHome: Boolean = false,
    val classicShowFloatingPowerButton: Boolean = false,
    val floatingButtonX: Float = app.modes.FloatingButtonDefaultFraction,
    val floatingButtonY: Float = app.modes.FloatingButtonDefaultFraction,
    val enableAllProxyGroup: Boolean = false,
    val showServerSearch: Boolean = false,
    val enableSubscriptionSwipe: Boolean = true,
    val proxyServerListSort: Int = ProxyHomeSortMode.Default.toAndroidValue(),
    val confirmDeletion: Boolean = true,
    val sendDeviceHeaders: Boolean = true,
    val installationUuid: String = "",
    // Shared appearance fields are stored as additive JSON keys so older settings.json files remain readable.
    /** Paint the app in the operating system's accent colour. */
    val dynamicColors: Boolean = false,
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
    val fontFamilyMode: Int? = FontFamilyModeUnbounded,
    val fontSizeMode: Int? = null,
    val fontWeightMode: Int? = null,
    val backgroundStyle: Int? = null,
    val backgroundPhotoDimPercent: Int? = null,
    val backgroundPhotoBlurPercent: Int? = null,
    val bottomBarSize: Int? = BottomBarSizeLarge,
    val classicButtonSize: Int? = null,
    val enableSeasonalEvents: Boolean = true,
    val customThemes: String = "",
    val connectionDisplayMode: Int? = null,
    /** Persisted routing fields exposed through the shared repository; UI/runtime wiring remains separate. */
    val routeDomainStrategy: Int = 0,
    val defaultRouteOutboundTag: String = DefaultRouteOutboundTag,
    val routeRules: List<RouteRule> = emptyList(),
    val nextRouteRuleId: Int = 10,
    val enableMux: Boolean = false,
    val muxConcurrency: String = DefaultMuxConcurrency,
    val muxXudpConcurrency: String = DefaultMuxXudpConcurrency,
    val muxXudpProxyUdp443: Int = DefaultMuxUdp443Mode,
    val enableNetworkAutomation: Boolean = false,
    val enableOnDemandVpn: Boolean = false,
    val networkAutomationRules: List<NetworkAutomationRule> = emptyList(),
    val enableAccessLog: Boolean = false,
    val logRetentionDays: Int = DefaultLogRetentionDays,
    val enableSniffing: Boolean = true,
    val enableSniffingRouteOnly: Boolean = true,
    val enableFragment: Boolean = false,
    val fragmentPackets: String = DefaultFragmentPackets,
    val fragmentLength: String = DefaultFragmentLength,
    val fragmentInterval: String = DefaultFragmentInterval,

    /** Routes the system through a TUN interface instead of the system proxy; needs host support. */
    val enableTunMode: Boolean = false,
    val tunMtu: String = VpnDefaults.MTU.toString(),
    val tunIpv4Cidr: String = VpnDefaults.IPV4_CIDR,
    val tunIpv6Cidr: String = VpnDefaults.IPV6_CIDR,
    val tunVpnDns: String = VpnDefaults.IPV4_DNS,
    /**
     * Android's "Local VPN DNS": in TUN mode the system resolves through the tunnel and Core answers.
     * Off, the system keeps its own resolvers, outside the VPN. An active profile can turn it off too.
     */
    val enableVpnLocalDns: Boolean = true,
    val tunTcpKeepAliveInterval: String = VpnDefaults.TCP_KEEP_ALIVE_INTERVAL,
    val tunTcpUserTimeout: String = VpnDefaults.TCP_USER_TIMEOUT,
    val enableStrictFullTunnel: Boolean = false,
    val autoConnectOnAppOpen: Boolean = false,
    /** Starts the application hidden when the user logs in; the Desktop counterpart of Android's boot start. */
    val launchOnLogin: Boolean = false,
    /**
     * The close button takes the window away and keeps SKIPI running in the tray; this machine's choice,
     * not backed up. On by default, as a VPN client is expected to stay up when its window is closed.
     */
    val closeToBackground: Boolean = true,
    /**
     * skipi://connect, disconnect, toggle and close act only when this is on: any web page can fire such a link, and
     * a disconnect shows the real address. A security choice of this machine, off by default and not backed up.
     */
    val allowExternalControl: Boolean = false,

    val languageTag: String? = null,
    val hapticsEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val autoCheckAppUpdates: Boolean = true,
    /** [AppUpdateChannel.id]; kept as text so a value this build does not know still loads (as Stable). */
    val appUpdateChannelId: String = AppUpdateChannel.Stable.id,
    /**
     * Link merging: Core spreads its connections over every network link. This machine's adapters are named by id,
     * so it is not backed up.
     */
    val multilink: MultilinkSettings = MultilinkSettings(),
    /** Which defaults the file was written under; always written, so a file without it is an older one. */
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault
    val settingsDefaultsVersion: Int = DesktopSettingsDefaultsVersion,
) {
    val appUpdateChannel: AppUpdateChannel get() = AppUpdateChannel.fromId(appUpdateChannelId)
}

/** Raised whenever a default changes; the values it replaced go into a table like [DefaultsBeforeVersion1]. */
const val DesktopSettingsDefaultsVersion = 1

private const val SettingsDefaultsVersionKey = "settingsDefaultsVersion"

/** What Desktop used where it now follows Android's defaults. */
private val DefaultsBeforeVersion1: Map<String, JsonElement> = mapOf(
    "subscriptionFetchTimeoutSeconds" to JsonPrimitive(30),
    "showTunnelMemory" to JsonPrimitive(true),
    "fontFamilyMode" to JsonNull,
    "bottomBarSize" to JsonNull,
    "themeMode" to JsonPrimitive(DesktopThemeMode.Dark.name),
)

object DesktopSettingsLibraries {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; coerceInputValues = true }

    fun defaultPath(): Path = Path.of(
        System.getenv("APPDATA")?.takeIf(String::isNotBlank) ?: System.getProperty("user.home"),
        "SKIPI",
        "settings.json",
    )

    fun loadDefault(): Result<DesktopAppSettings> = load(defaultPath())
    fun saveDefault(settings: DesktopAppSettings): Result<Unit> = save(defaultPath(), settings)

    fun load(path: Path): Result<DesktopAppSettings> = runCatching {
        if (!Files.exists(path)) DesktopAppSettings()
        else Files.readString(path, StandardCharsets.UTF_8)
            .takeIf(String::isNotBlank)
            ?.let { content -> json.decodeFromJsonElement<DesktopAppSettings>(keepingOlderDefaults(content)) }
            ?.normalized()
            ?: DesktopAppSettings()
    }

    /**
     * A file leaves out every value equal to the default it was written under. Where a default has changed since, an
     * older file gets the old one filled in, so its user keeps what they have been seeing.
     */
    private fun keepingOlderDefaults(content: String): JsonObject {
        val stored = json.parseToJsonElement(content).jsonObject
        if (SettingsDefaultsVersionKey in stored) return stored
        return JsonObject(DefaultsBeforeVersion1 + stored)
    }

    fun save(path: Path, settings: DesktopAppSettings): Result<Unit> = runCatching {
        val normalized = settings.normalized(validate = true)
        path.parent?.let(Files::createDirectories)
        writeTextAtomically(path, json.encodeToString(normalized))
    }

}

val DesktopCoreLogLevels = listOf("debug", "info", "warning", "error", "none")

/** Android's retention choices in days; 0 keeps logs indefinitely. */
val DesktopLogRetentionDays = listOf(1, 3, 7, 14, 30, 0)
const val DefaultLogRetentionDays = 7

/**
 * Normalizes persisted settings without letting a Windows-only preference leak
 * into macOS/Linux. The SOCKS listener remains independent: its address may be
 * exposed to a LAN, while the Windows HTTP inbound is always loopback-only.
 */
internal fun DesktopAppSettings.normalized(
    validate: Boolean = false,
    supportsSystemProxy: Boolean = isDesktopSystemProxySupported(),
    supportsWindowsSystemProxy: Boolean = supportsSystemProxy,
): DesktopAppSettings {
    if (validate) {
        require(localProxyPort in 1..65_535) { "Local proxy port must be in 1..65535" }
        require(localHttpProxyPort in 1..65_535) { "Local HTTP proxy port must be in 1..65535" }
        require(localHttpProxyPort != localProxyPort) {
            "Local HTTP proxy port must differ from the SOCKS port"
        }
        require(localProxyListenAddress.isNotBlank()) { "Local proxy listen address must not be blank" }
        require(subscriptionFetchTimeoutSeconds in 10..120) { "Subscription timeout must be in 10..120 seconds" }
        require(coreLogLevel.trim().lowercase() in DesktopCoreLogLevels) {
            "Xray log level must be one of: ${DesktopCoreLogLevels.joinToString()}"
        }
    }
    val normalizedSocksPort = localProxyPortRaw
        ?.toIntOrNull()
        ?.takeIf { it in 1..65_535 }
        ?: localProxyPort.takeIf { it in 1..65_535 }
        ?: DefaultLocalSocksPort
    val fallbackHttpProxyPort = DefaultLocalHttpProxyPort
        .takeIf { it != normalizedSocksPort }
        ?: DefaultLocalHttpProxyPort + 1
    val normalizedHttpProxyPort = localHttpProxyPort
        .takeIf { it in 1..65_535 && it != normalizedSocksPort }
        ?: fallbackHttpProxyPort
    val normalizedListenAddress = localProxyListenAddress.trim().ifBlank { "127.0.0.1" }
    val effectiveSupported = supportsWindowsSystemProxy && supportsSystemProxy
    val effectiveSystemProxy = (useWindowsSystemProxy || useSystemProxy) && effectiveSupported
    return copy(
        localProxyPort = normalizedSocksPort,
        localHttpProxyPort = normalizedHttpProxyPort,
        localProxyListenAddress = normalizedListenAddress,
        useSystemProxy = effectiveSystemProxy,
        useWindowsSystemProxy = effectiveSystemProxy,
        // The system proxy points at the HTTP inbound, so a file that had it on keeps the inbound on.
        enableLocalHttpProxy = enableLocalHttpProxy || effectiveSystemProxy,
        coreLogLevel = coreLogLevel.trim().lowercase().takeIf { it in DesktopCoreLogLevels } ?: "error",
        subscriptionUserAgents = normalizeSkipiUserAgents(subscriptionUserAgents.ifEmpty { DefaultSubscriptionUserAgents }),
        subscriptionFetchTimeoutSeconds = subscriptionFetchTimeoutSeconds.coerceIn(10, 120),
        logRetentionDays = logRetentionDays.takeIf { it in DesktopLogRetentionDays } ?: DefaultLogRetentionDays,
        sendDeviceHeaders = sendDeviceHeaders,
        installationUuid = installationUuid.trim(),
        tunMtu = tunMtu.takeIf(::isValidTunMtu) ?: VpnDefaults.MTU.toString(),
        tunIpv4Cidr = tunIpv4Cidr.takeIf(::isValidTunIpv4Cidr) ?: VpnDefaults.IPV4_CIDR,
        tunIpv6Cidr = tunIpv6Cidr.takeIf(::isValidTunIpv6Cidr) ?: VpnDefaults.IPV6_CIDR,
        tunVpnDns = tunVpnDns.takeIf(::isValidTunVpnDns) ?: VpnDefaults.IPV4_DNS,
        tunTcpKeepAliveInterval = tunTcpKeepAliveInterval.takeIf(::isValidTunTcpKeepAliveInterval)
            ?: VpnDefaults.TCP_KEEP_ALIVE_INTERVAL,
        tunTcpUserTimeout = tunTcpUserTimeout.takeIf(::isValidTunTcpUserTimeout) ?: VpnDefaults.TCP_USER_TIMEOUT,
    )
}

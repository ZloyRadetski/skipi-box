// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import android.content.SharedPreferences
import app.AppState
import features.updater.AppUpdateChannel
import features.updater.AppUpdateDownloadStatus
import features.updater.AppUpdateInfo
import platform.parseLocalProxyAuthMode
import app.modes.ColorModeThemeDark
import app.modes.ColorModeThemeLight
import app.modes.ColorModeThemeSystem
import app.modes.normalizeClassicButtonSize
import app.modes.normalizeColorMode
import app.modes.normalizeFontFamilyMode
import app.modes.normalizeFontSizeMode
import app.modes.normalizeFontWeightMode
import app.modes.normalizeLanguageMode
import app.modes.normalizeAppIcon
import features.subscription.normalizeSkipiUserAgent
import features.subscription.normalizeSkipiUserAgents
import kotlinx.serialization.decodeFromString

/** Decodes every stored setting; a missing key keeps the default of [AppState]. */
internal fun readAppState(preferences: SharedPreferences): AppState {
    val defaults = AppState()
    val trafficConfigs = preferences.getTrafficConfigList(
        KeyTrafficConfigs,
        defaults.trafficConfigs,
    ).ifEmpty { defaults.trafficConfigs }
    val nextTrafficConfigId = maxOf(
        preferences.getInt(KeyNextTrafficConfigId, defaults.nextTrafficConfigId),
        (trafficConfigs.maxOfOrNull { config -> config.id } ?: 0) + 1,
    )
    val activeTrafficConfigId = preferences.getInt(
        KeyActiveTrafficConfigId,
        defaults.activeTrafficConfigId,
    ).takeIf { id -> trafficConfigs.any { config -> config.id == id } }
        ?: trafficConfigs.first().id
    val customResourceFiles = preferences.getCustomResourceFileList(
        KeyCustomResourceFiles,
        defaults.customResourceFiles,
    )
    val nextCustomResourceFileId = maxOf(
        preferences.getInt(KeyNextCustomResourceFileId, defaults.nextCustomResourceFileId),
        (customResourceFiles.maxOfOrNull { file -> file.id } ?: 0) + 1,
    )
    return defaults.copy(
        appIcon = preferences.getInt(KeyAppIcon, defaults.appIcon).let(::normalizeAppIcon),
        colorMode = preferences.getInt(KeyColorMode, defaults.colorMode).let(::normalizeStoredColorMode),
        languageMode = preferences.getInt(KeyLanguageMode, defaults.languageMode).let(::normalizeLanguageMode),
        fontFamilyMode = preferences.getInt(KeyFontFamilyMode, defaults.fontFamilyMode).let(::normalizeFontFamilyMode),
        fontSizeMode = preferences.getInt(KeyFontSizeMode, defaults.fontSizeMode).let(::normalizeFontSizeMode),
        fontWeightMode = preferences.getInt(KeyFontWeightMode, defaults.fontWeightMode).let(::normalizeFontWeightMode),
        enableMaterialYou = preferences.getBoolean(KeyEnableMaterialYou, defaults.enableMaterialYou),
        seedIndex = preferences.getInt(KeySeedIndex, defaults.seedIndex),
        customMaterialYouSeed = if (preferences.contains(KeyCustomMaterialYouSeed)) preferences.getLong(KeyCustomMaterialYouSeed, 0L) else defaults.customMaterialYouSeed,
        enableCustomColors = preferences.getBoolean(KeyEnableCustomColors, defaults.enableCustomColors),
        customAccentColor = if (preferences.contains(KeyCustomAccentColor)) preferences.getLong(KeyCustomAccentColor, 0L) else defaults.customAccentColor,
        customBackgroundColor = if (preferences.contains(KeyCustomBackgroundColor)) preferences.getLong(KeyCustomBackgroundColor, 0L) else defaults.customBackgroundColor,
        customSurfaceColor = if (preferences.contains(KeyCustomSurfaceColor)) preferences.getLong(KeyCustomSurfaceColor, 0L) else defaults.customSurfaceColor,
        customSurfaceVariantColor = if (preferences.contains(KeyCustomSurfaceVariantColor)) preferences.getLong(KeyCustomSurfaceVariantColor, 0L) else defaults.customSurfaceVariantColor,
        customTextColor = if (preferences.contains(KeyCustomTextColor)) preferences.getLong(KeyCustomTextColor, 0L) else defaults.customTextColor,
        customTextSecondaryColor = if (preferences.contains(KeyCustomTextSecondaryColor)) preferences.getLong(KeyCustomTextSecondaryColor, 0L) else defaults.customTextSecondaryColor,
        customStatusRunningColor = if (preferences.contains(KeyCustomStatusRunningColor)) preferences.getLong(KeyCustomStatusRunningColor, 0L) else defaults.customStatusRunningColor,
        customStatusStoppedColor = if (preferences.contains(KeyCustomStatusStoppedColor)) preferences.getLong(KeyCustomStatusStoppedColor, 0L) else defaults.customStatusStoppedColor,
        customPingFastColor = if (preferences.contains(KeyCustomPingFastColor)) preferences.getLong(KeyCustomPingFastColor, 0L) else defaults.customPingFastColor,
        customPingMediumColor = if (preferences.contains(KeyCustomPingMediumColor)) preferences.getLong(KeyCustomPingMediumColor, 0L) else defaults.customPingMediumColor,
        customPingSlowColor = if (preferences.contains(KeyCustomPingSlowColor)) preferences.getLong(KeyCustomPingSlowColor, 0L) else defaults.customPingSlowColor,
        customCategoryIconColor = if (preferences.contains(KeyCustomCategoryIconColor)) {
            preferences.getLong(KeyCustomCategoryIconColor, 0L)
        } else if (preferences.contains(KeyCustomCategoryAppearanceColor)) {
            preferences.getLong(KeyCustomCategoryAppearanceColor, 0L)
        } else {
            defaults.customCategoryIconColor
        },
        customCategoryIconGlyphColor = if (preferences.contains(KeyCustomCategoryIconGlyphColor)) preferences.getLong(KeyCustomCategoryIconGlyphColor, 0L) else defaults.customCategoryIconGlyphColor,
        customProtocolVlessColor = if (preferences.contains(KeyCustomProtocolVlessColor)) preferences.getLong(KeyCustomProtocolVlessColor, 0L) else defaults.customProtocolVlessColor,
        customProtocolVmessColor = if (preferences.contains(KeyCustomProtocolVmessColor)) preferences.getLong(KeyCustomProtocolVmessColor, 0L) else defaults.customProtocolVmessColor,
        customProtocolHysteria2Color = if (preferences.contains(KeyCustomProtocolHysteria2Color)) preferences.getLong(KeyCustomProtocolHysteria2Color, 0L) else defaults.customProtocolHysteria2Color,
        customProtocolTrojanColor = if (preferences.contains(KeyCustomProtocolTrojanColor)) preferences.getLong(KeyCustomProtocolTrojanColor, 0L) else defaults.customProtocolTrojanColor,
        customProtocolShadowsocksColor = if (preferences.contains(KeyCustomProtocolShadowsocksColor)) preferences.getLong(KeyCustomProtocolShadowsocksColor, 0L) else defaults.customProtocolShadowsocksColor,
        customProtocolWireguardColor = if (preferences.contains(KeyCustomProtocolWireguardColor)) preferences.getLong(KeyCustomProtocolWireguardColor, 0L) else defaults.customProtocolWireguardColor,
        customProtocolSocksColor = if (preferences.contains(KeyCustomProtocolSocksColor)) preferences.getLong(KeyCustomProtocolSocksColor, 0L) else defaults.customProtocolSocksColor,
        customProtocolHttpColor = if (preferences.contains(KeyCustomProtocolHttpColor)) preferences.getLong(KeyCustomProtocolHttpColor, 0L) else defaults.customProtocolHttpColor,
        customProtocolStrategyColor = if (preferences.contains(KeyCustomProtocolStrategyColor)) preferences.getLong(KeyCustomProtocolStrategyColor, 0L) else defaults.customProtocolStrategyColor,
        customProtocolChainColor = if (preferences.contains(KeyCustomProtocolChainColor)) preferences.getLong(KeyCustomProtocolChainColor, 0L) else defaults.customProtocolChainColor,
        customProtocolJsonColor = if (preferences.contains(KeyCustomProtocolJsonColor)) preferences.getLong(KeyCustomProtocolJsonColor, 0L) else defaults.customProtocolJsonColor,
        customProtocolMasqueColor = if (preferences.contains(KeyCustomProtocolMasqueColor)) preferences.getLong(KeyCustomProtocolMasqueColor, 0L) else defaults.customProtocolMasqueColor,
        nextSubscriptionGroupId = preferences.getInt(
            KeyNextSubscriptionGroupId,
            defaults.nextSubscriptionGroupId,
        ),
        enableAllProxyGroup = preferences.getBoolean(KeyEnableAllProxyGroup, defaults.enableAllProxyGroup),
        enableDeletionConfirmation = preferences.getBoolean(
            KeyEnableDeletionConfirmation,
            defaults.enableDeletionConfirmation,
        ),
        runMode = defaults.runMode,
        enableResolveProxyServerDomain = preferences.getBoolean(
            KeyEnableResolveProxyServerDomain,
            defaults.enableResolveProxyServerDomain,
        ),
        enableVpnLocalDns = preferences.getBoolean(KeyEnableVpnLocalDns, defaults.enableVpnLocalDns),
        localProxyPort = preferences.getString(KeyLocalProxyPort, defaults.localProxyPort) ?: defaults.localProxyPort,
        enableDynamicLocalProxyPort = preferences.getBoolean(
            KeyEnableDynamicLocalProxyPort,
            defaults.enableDynamicLocalProxyPort,
        ),
        localProxyListenAllInterfaces = preferences.getBoolean(
            KeyLocalProxyListenAllInterfaces,
            defaults.localProxyListenAllInterfaces,
        ),
        enableLocalProxyAuth = preferences.getBoolean(
            KeyEnableLocalProxyAuth,
            defaults.enableLocalProxyAuth,
        ),
        localProxyUsername = preferences.getString(
            KeyLocalProxyUsername,
            defaults.localProxyUsername,
        ) ?: defaults.localProxyUsername,
        localProxyPassword = preferences.getString(
            KeyLocalProxyPassword,
            defaults.localProxyPassword,
        ) ?: defaults.localProxyPassword,
        localProxyAuthMode = parseLocalProxyAuthMode(
            preferences.getString(KeyLocalProxyAuthMode, null),
            defaults.localProxyAuthMode,
        ),
        enableLocalHttpProxy = preferences.getBoolean(
            KeyEnableLocalHttpProxy,
            defaults.enableLocalHttpProxy,
        ),
        localHttpProxyPort = preferences.getString(
            KeyLocalHttpProxyPort,
            defaults.localHttpProxyPort,
        ) ?: defaults.localHttpProxyPort,
        enableLocalHttpProxyAuth = preferences.getBoolean(
            KeyEnableLocalHttpProxyAuth,
            defaults.enableLocalHttpProxyAuth,
        ),
        localHttpProxyAuthMode = parseLocalProxyAuthMode(
            preferences.getString(KeyLocalHttpProxyAuthMode, null),
            defaults.localHttpProxyAuthMode,
        ),
        localHttpProxyUsername = preferences.getString(
            KeyLocalHttpProxyUsername,
            defaults.localHttpProxyUsername,
        ) ?: defaults.localHttpProxyUsername,
        localHttpProxyPassword = preferences.getString(
            KeyLocalHttpProxyPassword,
            defaults.localHttpProxyPassword,
        ) ?: defaults.localHttpProxyPassword,
        enableVpnAppendHttpProxy = preferences.getBoolean(
            KeyEnableVpnAppendHttpProxy,
            defaults.enableVpnAppendHttpProxy,
        ),
        enableVpnHevTun = preferences.getBoolean(
            KeyEnableVpnHevTun,
            defaults.enableVpnHevTun,
        ),
        enableKillSwitch = preferences.getBoolean(KeyEnableKillSwitch, defaults.enableKillSwitch),
        enableStrictFullTunnel = preferences.getBoolean(
            KeyEnableStrictFullTunnel,
            defaults.enableStrictFullTunnel,
        ),
        tunMtu = preferences.getString(KeyTunMtu, defaults.tunMtu) ?: defaults.tunMtu,
        tunVpnDns = preferences.getString(KeyTunVpnDns, defaults.tunVpnDns) ?: defaults.tunVpnDns,
        tunIpv4Cidr = preferences.getString(KeyTunIpv4Cidr, defaults.tunIpv4Cidr) ?: defaults.tunIpv4Cidr,
        tunIpv6Cidr = preferences.getString(KeyTunIpv6Cidr, defaults.tunIpv6Cidr) ?: defaults.tunIpv6Cidr,
        enableWakeLock = preferences.getBoolean(KeyEnableWakeLock, defaults.enableWakeLock),
        enableSeamlessNetworkSwitching = preferences.getBoolean(
            KeyEnableSeamlessNetworkSwitching,
            defaults.enableSeamlessNetworkSwitching,
        ),
        enableNetworkAutomation = preferences.getBoolean(
            KeyEnableNetworkAutomation,
            defaults.enableNetworkAutomation,
        ),
        enableOnDemandVpn = preferences.getBoolean(
            KeyEnableOnDemandVpn,
            defaults.enableOnDemandVpn,
        ),
        networkAutomationRules = preferences.getNetworkAutomationRuleList(
            KeyNetworkAutomationRules,
            defaults.networkAutomationRules,
        ),
        tunTcpKeepAliveInterval = preferences.getString(
            KeyTunTcpKeepAliveInterval,
            defaults.tunTcpKeepAliveInterval,
        ) ?: defaults.tunTcpKeepAliveInterval,
        tunTcpUserTimeout = preferences.getString(
            KeyTunTcpUserTimeout,
            defaults.tunTcpUserTimeout,
        ) ?: defaults.tunTcpUserTimeout,
        nextProxyServerId = preferences.getInt(KeyNextProxyServerId, defaults.nextProxyServerId),
        selectedProxyServerId = preferences.getInt(KeySelectedProxyServerId, defaults.selectedProxyServerId),
        pinnedProxyServerIds = preferences.getStringSet(KeyPinnedProxyServerIds, null)
            ?.mapNotNullTo(mutableSetOf(), String::toIntOrNull)
            ?: defaults.pinnedProxyServerIds,
        proxyServerListSort = preferences.getInt(KeyProxyServerListSort, defaults.proxyServerListSort),
        subscriptionPingMode = preferences.getInt(KeySubscriptionPingMode, defaults.subscriptionPingMode),
        subscriptionPingUrl = preferences.getString(KeySubscriptionPingUrl, defaults.subscriptionPingUrl)
            ?: defaults.subscriptionPingUrl,
        subscriptionPingTimeoutMillis = preferences.getString(
            KeySubscriptionPingTimeoutMillis,
            defaults.subscriptionPingTimeoutMillis,
        ) ?: defaults.subscriptionPingTimeoutMillis,
        subscriptionPingConcurrency = preferences.getInt(
            KeySubscriptionPingConcurrency,
            defaults.subscriptionPingConcurrency,
        ).coerceIn(1, 64),
        subscriptionUserAgents = normalizeSkipiUserAgents(
            preferences.getStringList(
                KeySubscriptionUserAgents,
                defaults.subscriptionUserAgents,
            ).ifEmpty { defaults.subscriptionUserAgents },
        ),
        enableSubscriptionDeviceHeaders = preferences.getBoolean(
            KeyEnableSubscriptionDeviceHeaders,
            defaults.enableSubscriptionDeviceHeaders,
        ),
        subscriptionFetchTimeoutSeconds = preferences.getInt(
            KeySubscriptionFetchTimeoutSeconds,
            defaults.subscriptionFetchTimeoutSeconds,
        ),
        enableSubscriptionExpiryNotifications = preferences.getBoolean(
            KeyEnableSubscriptionExpiryNotifications,
            defaults.enableSubscriptionExpiryNotifications,
        ),
        subscriptionExpiryReminders = preferences.getStringList(
            KeySubscriptionExpiryReminders,
            defaults.subscriptionExpiryReminders.map { it.toSerializedString() },
        ).mapNotNull { features.subscription.SubscriptionExpiryReminder.fromSerializedStringOrNull(it) }
            .ifEmpty { defaults.subscriptionExpiryReminders },
        trafficConfigs = trafficConfigs,
        nextTrafficConfigId = nextTrafficConfigId,
        activeTrafficConfigId = activeTrafficConfigId,
        routeDomainStrategy = preferences.getInt(KeyRouteDomainStrategy, defaults.routeDomainStrategy),
        defaultRouteOutboundTag = preferences.getString(
            KeyDefaultRouteOutboundTag,
            defaults.defaultRouteOutboundTag,
        ) ?: defaults.defaultRouteOutboundTag,
        nextRouteRuleId = preferences.getInt(KeyNextRouteRuleId, defaults.nextRouteRuleId),
        coreLogLevel = preferences.getInt(KeyCoreLogLevel, defaults.coreLogLevel),
        enableAccessLog = preferences.getBoolean(KeyEnableAccessLog, defaults.enableAccessLog),
        logRetentionDays = preferences.getInt(KeyLogRetentionDays, defaults.logRetentionDays),
        multilink = features.multilink.decodeMultilinkSettings(preferences.getString(KeyMultilink, null)),
        resourceFileSource = preferences.getInt(KeyResourceFileSource, defaults.resourceFileSource),
        customResourceFileGeoIpUrl = preferences.getString(
            KeyCustomResourceFileGeoIpUrl,
            defaults.customResourceFileGeoIpUrl,
        ) ?: defaults.customResourceFileGeoIpUrl,
        customResourceFileGeoSiteUrl = preferences.getString(
            KeyCustomResourceFileGeoSiteUrl,
            defaults.customResourceFileGeoSiteUrl,
        ) ?: defaults.customResourceFileGeoSiteUrl,
        customResourceFileGeoIpOnlyCnPrivateUrl = preferences.getString(
            KeyCustomResourceFileGeoIpOnlyCnPrivateUrl,
            defaults.customResourceFileGeoIpOnlyCnPrivateUrl,
        ) ?: defaults.customResourceFileGeoIpOnlyCnPrivateUrl,
        customResourceFileDirectCidrIpv4Url = preferences.getString(
            KeyCustomResourceFileDirectCidrIpv4Url,
            defaults.customResourceFileDirectCidrIpv4Url,
        ) ?: defaults.customResourceFileDirectCidrIpv4Url,
        customResourceFileDirectCidrIpv6Url = preferences.getString(
            KeyCustomResourceFileDirectCidrIpv6Url,
            defaults.customResourceFileDirectCidrIpv6Url,
        ) ?: defaults.customResourceFileDirectCidrIpv6Url,
        customResourceFiles = customResourceFiles,
        nextCustomResourceFileId = nextCustomResourceFileId,
        resourceFileUserAgent = normalizeSkipiUserAgent(
            preferences.getString(
                KeyResourceFileUserAgent,
                defaults.resourceFileUserAgent,
            ) ?: defaults.resourceFileUserAgent,
        ),
        enableSniffing = preferences.getBoolean(KeyEnableSniffing, defaults.enableSniffing),
        enableSniffingRouteOnly = preferences.getBoolean(
            KeyEnableSniffingRouteOnly,
            defaults.enableSniffingRouteOnly,
        ),
        enableMux = preferences.getBoolean(KeyEnableMux, defaults.enableMux),
        muxConcurrency = preferences.getString(KeyMuxConcurrency, defaults.muxConcurrency) ?: defaults.muxConcurrency,
        muxXudpConcurrency = preferences.getString(
            KeyMuxXudpConcurrency,
            defaults.muxXudpConcurrency,
        ) ?: defaults.muxXudpConcurrency,
        muxXudpProxyUdp443 = preferences.getInt(KeyMuxXudpProxyUdp443, defaults.muxXudpProxyUdp443),
        enableFragment = preferences.getBoolean(KeyEnableFragment, defaults.enableFragment),
        fragmentPackets = preferences.getString(
            KeyFragmentPackets,
            defaults.fragmentPackets,
        ) ?: defaults.fragmentPackets,
        fragmentLength = preferences.getString(
            KeyFragmentLength,
            defaults.fragmentLength,
        ) ?: defaults.fragmentLength,
        fragmentInterval = preferences.getString(
            KeyFragmentInterval,
            defaults.fragmentInterval,
        ) ?: defaults.fragmentInterval,
        enableTrafficStatsNotification = preferences.getBoolean(
            KeyEnableTrafficStatsNotification,
            defaults.enableTrafficStatsNotification,
        ),
        trafficStatsNotificationRefreshIntervalSeconds = preferences.getInt(
            KeyTrafficStatsNotificationRefreshIntervalSeconds,
            defaults.trafficStatsNotificationRefreshIntervalSeconds,
        ).coerceIn(
            app.MinTrafficStatsNotificationRefreshIntervalSeconds,
            app.MaxTrafficStatsNotificationRefreshIntervalSeconds,
        ),
        enableResourceFileNotifications = preferences.getBoolean(
            KeyEnableResourceFileNotifications,
            defaults.enableResourceFileNotifications,
        ),
        showServerSearch = preferences.getBoolean(
            KeyShowServerSearch,
            defaults.showServerSearch,
        ),
        connectionDisplayMode = preferences.getInt(
            KeyConnectionDisplayMode,
            defaults.connectionDisplayMode,
        ),
        pinConnectionPanelOnHome = preferences.getBoolean(
            KeyPinConnectionPanelOnHome,
            defaults.pinConnectionPanelOnHome,
        ),
        enableSubscriptionSwipe = preferences.getBoolean(
            KeyEnableSubscriptionSwipe,
            defaults.enableSubscriptionSwipe,
        ),
        backgroundStyle = preferences.getInt(
            KeyBackgroundStyle,
            defaults.backgroundStyle,
        ),
        backgroundPhotoDimPercent = preferences.getInt(
            KeyBackgroundPhotoDimPercent,
            defaults.backgroundPhotoDimPercent,
        ),
        backgroundPhotoBlurPercent = preferences.getInt(
            KeyBackgroundPhotoBlurPercent,
            defaults.backgroundPhotoBlurPercent,
        ),
        bottomBarSize = preferences.getInt(
            KeyBottomBarSize,
            defaults.bottomBarSize,
        ),
        floatingButtonX = app.modes.normalizeFloatingButtonFraction(
            preferences.getFloat(KeyFloatingButtonX, defaults.floatingButtonX),
        ),
        floatingButtonY = app.modes.normalizeFloatingButtonFraction(
            preferences.getFloat(KeyFloatingButtonY, defaults.floatingButtonY),
        ),
        classicButtonSize = normalizeClassicButtonSize(
            preferences.getInt(KeyClassicButtonSize, defaults.classicButtonSize),
        ),
        enableSeasonalEvents = preferences.getBoolean(KeyEnableSeasonalEvents, defaults.enableSeasonalEvents),
        customThemes = preferences.getString(KeyCustomThemes, null) ?: defaults.customThemes,
        enableHaptics = preferences.getBoolean(
            KeyEnableHaptics,
            defaults.enableHaptics,
        ),
        hasCompletedOnboarding = preferences.getBoolean(
            KeyHasCompletedOnboarding,
            defaults.hasCompletedOnboarding,
        ),
        classicShowFloatingPowerButton = preferences.getBoolean(
            KeyClassicShowFloatingPowerButton,
            defaults.classicShowFloatingPowerButton,
        ),
        showTunnelMemoryOnHome = preferences.getBoolean(
            KeyShowTunnelMemoryOnHome,
            defaults.showTunnelMemoryOnHome,
        ),
        showTunnelIpOnHome = preferences.getBoolean(
            KeyShowTunnelIpOnHome,
            defaults.showTunnelIpOnHome,
        ),
        maskTunnelIpOnHome = preferences.getBoolean(
            KeyMaskTunnelIpOnHome,
            defaults.maskTunnelIpOnHome,
        ),
        enableBroadcastControl = preferences.getBoolean(
            KeyEnableBroadcastControl,
            defaults.enableBroadcastControl,
        ),
        enableIpv6 = preferences.getBoolean(KeyEnableIpv6, defaults.enableIpv6),
        enableIpv6Prefer = preferences.getBoolean(KeyEnableIpv6Prefer, defaults.enableIpv6Prefer),
        enableFakeDns = preferences.getBoolean(KeyEnableFakeDns, defaults.enableFakeDns),
        proxyDns = preferences.getStringList(KeyProxyDns, defaults.proxyDns),
        directDns = preferences.getStringList(KeyDirectDns, defaults.directDns),
        directDnsDomains = preferences.getStringList(KeyDirectDnsDomains, defaults.directDnsDomains),
        enableDirectDnsForProxyServerDomains = preferences.getBoolean(
            KeyEnableDirectDnsForProxyServerDomains,
            defaults.enableDirectDnsForProxyServerDomains,
        ),
        dnsHosts = preferences.getStringList(KeyDnsHosts, defaults.dnsHosts),
        serviceControl = preferences.getServiceControl(defaults.serviceControl),
        proxyAppListMode = preferences.getInt(KeyProxyAppListMode, defaults.proxyAppListMode),
        autoCheckAppUpdates = preferences.getBoolean(KeyAutoCheckAppUpdates, defaults.autoCheckAppUpdates),
        appUpdateChannel = AppUpdateChannel.fromId(preferences.getString(KeyAppUpdateChannel, null)),
        autoInstallAppUpdatesAtNight = preferences.getBoolean(KeyAutoInstallAppUpdatesAtNight, defaults.autoInstallAppUpdatesAtNight),
        updateAppViaProxy = preferences.getBoolean(KeyUpdateAppViaProxy, defaults.updateAppViaProxy),
        availableAppUpdate = preferences.getAppUpdateInfo(defaults.availableAppUpdate),
        dismissedUpdateVersion = preferences.getString(KeyDismissedUpdateVersion, defaults.dismissedUpdateVersion) ?: defaults.dismissedUpdateVersion,
        appUpdateDownloadStatus = preferences.getAppUpdateDownloadStatus(defaults.appUpdateDownloadStatus),
        appUpdateDownloadedBytes = preferences.getLong(KeyAppUpdateDownloadedBytes, defaults.appUpdateDownloadedBytes),
        appUpdateTotalBytes = preferences.getLong(KeyAppUpdateTotalBytes, defaults.appUpdateTotalBytes),
        appUpdateApkFilePath = preferences.getString(KeyAppUpdateApkFilePath, defaults.appUpdateApkFilePath),
        appUpdateDownloadError = preferences.getString(KeyAppUpdateDownloadError, defaults.appUpdateDownloadError),
        appUpdateDownloadIsAutomatic = preferences.getBoolean(
            KeyAppUpdateDownloadIsAutomatic,
            defaults.appUpdateDownloadIsAutomatic,
        ),
        autoConnectOnBoot = preferences.getBoolean(KeyAutoConnectOnBoot, defaults.autoConnectOnBoot),
        autoConnectOnAppOpen = preferences.getBoolean(KeyAutoConnectOnAppOpen, defaults.autoConnectOnAppOpen),
    )
}

private fun SharedPreferences.getAppUpdateInfo(default: AppUpdateInfo?): AppUpdateInfo? {
    val serialized = getString(KeyAvailableAppUpdate, null) ?: return default
    return runCatching { AppUpdateJson.decodeFromString<AppUpdateInfo>(serialized) }.getOrDefault(default)
}

private fun SharedPreferences.getAppUpdateDownloadStatus(
    default: AppUpdateDownloadStatus,
): AppUpdateDownloadStatus {
    val serialized = getString(KeyAppUpdateDownloadStatus, null) ?: return default
    return AppUpdateDownloadStatus.values().firstOrNull { it.name == serialized } ?: default
}

internal fun normalizeStoredColorMode(storedMode: Int): Int = when (storedMode) {
    ColorModeThemeSystem,
    ColorModeThemeLight,
    ColorModeThemeDark -> storedMode
    else -> normalizeColorMode(storedMode)
}

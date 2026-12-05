// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import android.content.SharedPreferences
import app.AppState
import app.modes.normalizeFontSizeMode
import kotlinx.serialization.encodeToString

internal fun SharedPreferences.Editor.putAppState(
    state: AppState,
    previous: AppState? = null,
): SharedPreferences.Editor {
    return putInt(KeyAppIcon, state.appIcon)
        .putInt(KeyColorMode, state.colorMode)
        .putInt(KeyLanguageMode, state.languageMode)
        .putInt(KeyFontFamilyMode, state.fontFamilyMode)
        .putInt(KeyFontSizeMode, normalizeFontSizeMode(state.fontSizeMode))
        .putInt(KeyFontWeightMode, state.fontWeightMode)
        .putBoolean(KeyEnableMaterialYou, state.enableMaterialYou)
        .putInt(KeySeedIndex, state.seedIndex)
        .apply {
            state.customMaterialYouSeed?.let { putLong(KeyCustomMaterialYouSeed, it) } ?: remove(KeyCustomMaterialYouSeed)
            putBoolean(KeyEnableCustomColors, state.enableCustomColors)
            state.customAccentColor?.let { putLong(KeyCustomAccentColor, it) } ?: remove(KeyCustomAccentColor)
            state.customBackgroundColor?.let { putLong(KeyCustomBackgroundColor, it) } ?: remove(KeyCustomBackgroundColor)
            state.customSurfaceColor?.let { putLong(KeyCustomSurfaceColor, it) } ?: remove(KeyCustomSurfaceColor)
            state.customSurfaceVariantColor?.let { putLong(KeyCustomSurfaceVariantColor, it) } ?: remove(KeyCustomSurfaceVariantColor)
            state.customTextColor?.let { putLong(KeyCustomTextColor, it) } ?: remove(KeyCustomTextColor)
            state.customTextSecondaryColor?.let { putLong(KeyCustomTextSecondaryColor, it) } ?: remove(KeyCustomTextSecondaryColor)
            state.customStatusRunningColor?.let { putLong(KeyCustomStatusRunningColor, it) } ?: remove(KeyCustomStatusRunningColor)
            state.customStatusStoppedColor?.let { putLong(KeyCustomStatusStoppedColor, it) } ?: remove(KeyCustomStatusStoppedColor)
            state.customPingFastColor?.let { putLong(KeyCustomPingFastColor, it) } ?: remove(KeyCustomPingFastColor)
            state.customPingMediumColor?.let { putLong(KeyCustomPingMediumColor, it) } ?: remove(KeyCustomPingMediumColor)
            state.customPingSlowColor?.let { putLong(KeyCustomPingSlowColor, it) } ?: remove(KeyCustomPingSlowColor)
            state.customCategoryIconColor?.let { putLong(KeyCustomCategoryIconColor, it) } ?: remove(KeyCustomCategoryIconColor)
            state.customCategoryIconGlyphColor?.let { putLong(KeyCustomCategoryIconGlyphColor, it) } ?: remove(KeyCustomCategoryIconGlyphColor)
            state.customProtocolVlessColor?.let { putLong(KeyCustomProtocolVlessColor, it) } ?: remove(KeyCustomProtocolVlessColor)
            state.customProtocolVmessColor?.let { putLong(KeyCustomProtocolVmessColor, it) } ?: remove(KeyCustomProtocolVmessColor)
            state.customProtocolHysteria2Color?.let { putLong(KeyCustomProtocolHysteria2Color, it) } ?: remove(KeyCustomProtocolHysteria2Color)
            state.customProtocolTrojanColor?.let { putLong(KeyCustomProtocolTrojanColor, it) } ?: remove(KeyCustomProtocolTrojanColor)
            state.customProtocolShadowsocksColor?.let { putLong(KeyCustomProtocolShadowsocksColor, it) } ?: remove(KeyCustomProtocolShadowsocksColor)
            state.customProtocolWireguardColor?.let { putLong(KeyCustomProtocolWireguardColor, it) } ?: remove(KeyCustomProtocolWireguardColor)
            state.customProtocolSocksColor?.let { putLong(KeyCustomProtocolSocksColor, it) } ?: remove(KeyCustomProtocolSocksColor)
            state.customProtocolHttpColor?.let { putLong(KeyCustomProtocolHttpColor, it) } ?: remove(KeyCustomProtocolHttpColor)
            state.customProtocolStrategyColor?.let { putLong(KeyCustomProtocolStrategyColor, it) } ?: remove(KeyCustomProtocolStrategyColor)
            state.customProtocolChainColor?.let { putLong(KeyCustomProtocolChainColor, it) } ?: remove(KeyCustomProtocolChainColor)
            state.customProtocolJsonColor?.let { putLong(KeyCustomProtocolJsonColor, it) } ?: remove(KeyCustomProtocolJsonColor)
            state.customProtocolMasqueColor?.let { putLong(KeyCustomProtocolMasqueColor, it) } ?: remove(KeyCustomProtocolMasqueColor)
        }
        .putInt(KeyNextSubscriptionGroupId, state.nextSubscriptionGroupId)
        .putBoolean(KeyEnableAllProxyGroup, state.enableAllProxyGroup)
        .putBoolean(KeyEnableDeletionConfirmation, state.enableDeletionConfirmation)
        .putBoolean(KeyEnableResolveProxyServerDomain, state.enableResolveProxyServerDomain)
        .putBoolean(KeyEnableVpnLocalDns, state.enableVpnLocalDns)
        .putString(KeyLocalProxyPort, state.localProxyPort)
        .putBoolean(KeyEnableDynamicLocalProxyPort, state.enableDynamicLocalProxyPort)
        .putBoolean(KeyLocalProxyListenAllInterfaces, state.localProxyListenAllInterfaces)
        .putBoolean(KeyEnableLocalProxyAuth, state.enableLocalProxyAuth)
        .putString(KeyLocalProxyUsername, state.localProxyUsername)
        .putString(KeyLocalProxyPassword, state.localProxyPassword)
        .putString(KeyLocalProxyAuthMode, state.localProxyAuthMode.name)
        .putBoolean(KeyEnableLocalHttpProxy, state.enableLocalHttpProxy)
        .putString(KeyLocalHttpProxyPort, state.localHttpProxyPort)
        .putBoolean(KeyEnableLocalHttpProxyAuth, state.enableLocalHttpProxyAuth)
        .putString(KeyLocalHttpProxyAuthMode, state.localHttpProxyAuthMode.name)
        .putString(KeyLocalHttpProxyUsername, state.localHttpProxyUsername)
        .putString(KeyLocalHttpProxyPassword, state.localHttpProxyPassword)
        .putBoolean(KeyEnableVpnAppendHttpProxy, state.enableVpnAppendHttpProxy)
        .putBoolean(KeyEnableVpnHevTun, state.enableVpnHevTun)
        .putBoolean(KeyEnableKillSwitch, state.enableKillSwitch)
        .putBoolean(KeyEnableStrictFullTunnel, state.enableStrictFullTunnel)
        .putString(KeyTunMtu, state.tunMtu)
        .putString(KeyTunVpnDns, state.tunVpnDns)
        .putString(KeyTunIpv4Cidr, state.tunIpv4Cidr)
        .putString(KeyTunIpv6Cidr, state.tunIpv6Cidr)
        .putBoolean(KeyEnableWakeLock, state.enableWakeLock)
        .putBoolean(KeyEnableSeamlessNetworkSwitching, state.enableSeamlessNetworkSwitching)
        .putBoolean(KeyEnableNetworkAutomation, state.enableNetworkAutomation)
        .putBoolean(KeyEnableOnDemandVpn, state.enableOnDemandVpn)
        .putIfChanged(previous?.networkAutomationRules, state.networkAutomationRules) {
            putNetworkAutomationRuleList(KeyNetworkAutomationRules, state.networkAutomationRules)
        }
        .putString(KeyTunTcpKeepAliveInterval, state.tunTcpKeepAliveInterval)
        .putString(KeyTunTcpUserTimeout, state.tunTcpUserTimeout)
        .putInt(KeyNextProxyServerId, state.nextProxyServerId)
        .putInt(KeySelectedProxyServerId, state.selectedProxyServerId)
        .putStringSet(KeyPinnedProxyServerIds, state.pinnedProxyServerIds.mapTo(mutableSetOf(), Int::toString))
        .putInt(KeyProxyServerListSort, state.proxyServerListSort)
        .putInt(KeySubscriptionPingMode, state.subscriptionPingMode)
        .putString(KeySubscriptionPingUrl, state.subscriptionPingUrl)
        .putString(KeySubscriptionPingTimeoutMillis, state.subscriptionPingTimeoutMillis)
        .putInt(KeySubscriptionPingConcurrency, state.subscriptionPingConcurrency)
        .putStringList(KeySubscriptionUserAgents, state.subscriptionUserAgents)
        .putBoolean(KeyEnableSubscriptionDeviceHeaders, state.enableSubscriptionDeviceHeaders)
        .putInt(KeySubscriptionFetchTimeoutSeconds, state.subscriptionFetchTimeoutSeconds)
        .putIfChanged(previous?.trafficConfigs, state.trafficConfigs) {
            putTrafficConfigList(KeyTrafficConfigs, state.trafficConfigs)
        }
        .putInt(KeyNextTrafficConfigId, state.nextTrafficConfigId)
        .putInt(KeyActiveTrafficConfigId, state.activeTrafficConfigId)
        .putInt(KeyRouteDomainStrategy, state.routeDomainStrategy)
        .putString(KeyDefaultRouteOutboundTag, state.defaultRouteOutboundTag)
        .putInt(KeyNextRouteRuleId, state.nextRouteRuleId)
        .putInt(KeyCoreLogLevel, state.coreLogLevel)
        .putBoolean(KeyEnableAccessLog, state.enableAccessLog)
        .putInt(KeyLogRetentionDays, state.logRetentionDays)
        .putString(KeyMultilink, features.multilink.encodeMultilinkSettings(state.multilink))
        .putInt(KeyResourceFileSource, state.resourceFileSource)
        .putString(KeyCustomResourceFileGeoIpUrl, state.customResourceFileGeoIpUrl)
        .putString(KeyCustomResourceFileGeoSiteUrl, state.customResourceFileGeoSiteUrl)
        .putString(KeyCustomResourceFileGeoIpOnlyCnPrivateUrl, state.customResourceFileGeoIpOnlyCnPrivateUrl)
        .putString(KeyCustomResourceFileDirectCidrIpv4Url, state.customResourceFileDirectCidrIpv4Url)
        .putString(KeyCustomResourceFileDirectCidrIpv6Url, state.customResourceFileDirectCidrIpv6Url)
        .putIfChanged(previous?.customResourceFiles, state.customResourceFiles) {
            putCustomResourceFileList(KeyCustomResourceFiles, state.customResourceFiles)
        }
        .putInt(KeyNextCustomResourceFileId, state.nextCustomResourceFileId)
        .putString(KeyResourceFileUserAgent, state.resourceFileUserAgent)
        .putBoolean(KeyEnableSniffing, state.enableSniffing)
        .putBoolean(KeyEnableSniffingRouteOnly, state.enableSniffingRouteOnly)
        .putBoolean(KeyEnableMux, state.enableMux)
        .putString(KeyMuxConcurrency, state.muxConcurrency)
        .putString(KeyMuxXudpConcurrency, state.muxXudpConcurrency)
        .putInt(KeyMuxXudpProxyUdp443, state.muxXudpProxyUdp443)
        .putBoolean(KeyEnableFragment, state.enableFragment)
        .putString(KeyFragmentPackets, state.fragmentPackets)
        .putString(KeyFragmentLength, state.fragmentLength)
        .putString(KeyFragmentInterval, state.fragmentInterval)
        .putBoolean(KeyEnableTrafficStatsNotification, state.enableTrafficStatsNotification)
        .putInt(
            KeyTrafficStatsNotificationRefreshIntervalSeconds,
            state.trafficStatsNotificationRefreshIntervalSeconds.coerceIn(
                app.MinTrafficStatsNotificationRefreshIntervalSeconds,
                app.MaxTrafficStatsNotificationRefreshIntervalSeconds,
            ),
        )
        .putBoolean(KeyEnableResourceFileNotifications, state.enableResourceFileNotifications)
        .putBoolean(KeyShowServerSearch, state.showServerSearch)
        .putInt(KeyConnectionDisplayMode, state.connectionDisplayMode)
        .putBoolean(KeyPinConnectionPanelOnHome, state.pinConnectionPanelOnHome)
        .putBoolean(KeyEnableSubscriptionSwipe, state.enableSubscriptionSwipe)
        .putInt(KeyBottomBarSize, state.bottomBarSize)
        .putInt(KeyClassicButtonSize, state.classicButtonSize)
        .putFloat(KeyFloatingButtonX, state.floatingButtonX)
        .putFloat(KeyFloatingButtonY, state.floatingButtonY)
        .putBoolean(KeyEnableSeasonalEvents, state.enableSeasonalEvents)
        .putIfChanged(previous?.customThemes, state.customThemes) {
            putString(KeyCustomThemes, state.customThemes)
        }
        .putBoolean(KeyHasCompletedOnboarding, state.hasCompletedOnboarding)
        .putBoolean(KeyClassicShowFloatingPowerButton, state.classicShowFloatingPowerButton)
        .putBoolean(KeyShowTunnelMemoryOnHome, state.showTunnelMemoryOnHome)
        .putBoolean(KeyShowTunnelIpOnHome, state.showTunnelIpOnHome)
        .putBoolean(KeyMaskTunnelIpOnHome, state.maskTunnelIpOnHome)
        .putBoolean(KeyEnableBroadcastControl, state.enableBroadcastControl)
        .putBoolean(KeyEnableIpv6, state.enableIpv6)
        .putBoolean(KeyEnableIpv6Prefer, state.enableIpv6Prefer)
        .putBoolean(KeyEnableFakeDns, state.enableFakeDns)
        .putStringList(KeyProxyDns, state.proxyDns)
        .putStringList(KeyDirectDns, state.directDns)
        .putStringList(KeyDirectDnsDomains, state.directDnsDomains)
        .putBoolean(KeyEnableDirectDnsForProxyServerDomains, state.enableDirectDnsForProxyServerDomains)
        .putStringList(KeyDnsHosts, state.dnsHosts)
        .putServiceControl(state.serviceControl)
        .putInt(KeyProxyAppListMode, state.proxyAppListMode)
        .putBoolean(KeyAutoCheckAppUpdates, state.autoCheckAppUpdates)
        .putString(KeyAppUpdateChannel, state.appUpdateChannel.id)
        .putBoolean(KeyAutoInstallAppUpdatesAtNight, state.autoInstallAppUpdatesAtNight)
        .putBoolean(KeyUpdateAppViaProxy, state.updateAppViaProxy)
        .putString(
            KeyAvailableAppUpdate,
            state.availableAppUpdate?.let { update -> AppUpdateJson.encodeToString(update) },
        )
        .putBoolean(KeyAutoConnectOnBoot, state.autoConnectOnBoot)
        .putBoolean(KeyAutoConnectOnAppOpen, state.autoConnectOnAppOpen)
        .putBoolean(KeyEnableHaptics, state.enableHaptics)
        .putInt(KeyBackgroundStyle, state.backgroundStyle)
        .putInt(KeyBackgroundPhotoDimPercent, state.backgroundPhotoDimPercent)
        .putInt(KeyBackgroundPhotoBlurPercent, state.backgroundPhotoBlurPercent)
        .putBoolean(KeyEnableSubscriptionExpiryNotifications, state.enableSubscriptionExpiryNotifications)
        .putStringList(
            KeySubscriptionExpiryReminders,
            state.subscriptionExpiryReminders.map { it.toSerializedString() },
        )
        .putString(KeyDismissedUpdateVersion, state.dismissedUpdateVersion)
        .putString(KeyAppUpdateDownloadStatus, state.appUpdateDownloadStatus.name)
        .putLong(KeyAppUpdateDownloadedBytes, state.appUpdateDownloadedBytes)
        .putLong(KeyAppUpdateTotalBytes, state.appUpdateTotalBytes)
        .putString(KeyAppUpdateApkFilePath, state.appUpdateApkFilePath)
        .putString(KeyAppUpdateDownloadError, state.appUpdateDownloadError)
        .putBoolean(KeyAppUpdateDownloadIsAutomatic, state.appUpdateDownloadIsAutomatic)
}

private inline fun <T> SharedPreferences.Editor.putIfChanged(
    previous: T?,
    next: T,
    write: SharedPreferences.Editor.() -> Unit,
): SharedPreferences.Editor {
    if (previous == null || previous != next) write()
    return this
}

/** Passes on to [editor] only the changes to [stored], so unchanged keys are not written again. */
internal class ChangedValuesEditor(
    private val stored: Map<String, *>,
    private val editor: SharedPreferences.Editor,
) : SharedPreferences.Editor by editor {
    override fun putString(key: String?, value: String?) = onChange(key, value) { editor.putString(key, value) }
    override fun putStringSet(key: String?, values: MutableSet<String>?) =
        onChange(key, values) { editor.putStringSet(key, values) }
    override fun putInt(key: String?, value: Int) = onChange(key, value) { editor.putInt(key, value) }
    override fun putLong(key: String?, value: Long) = onChange(key, value) { editor.putLong(key, value) }
    override fun putFloat(key: String?, value: Float) = onChange(key, value) { editor.putFloat(key, value) }
    override fun putBoolean(key: String?, value: Boolean) = onChange(key, value) { editor.putBoolean(key, value) }
    override fun remove(key: String?) = onChange(key, null) { editor.remove(key) }

    /** Returns this editor, not the wrapped one, so chained calls stay filtered. */
    private inline fun onChange(key: String?, value: Any?, write: () -> Unit): SharedPreferences.Editor {
        if (stored[key] != value) write()
        return this
    }
}

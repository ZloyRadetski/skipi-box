// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.settings.GeneralSettingsValues
import features.backup.AppBackupData
import features.backup.AppBackupFile
import features.backup.AppBackupFormat
import features.backup.AppBackupProxyServer
import features.backup.AppBackupSettings
import features.backup.AppBackupSubscriptionGroup
import features.backup.AppBackupWarning
import features.backup.CurrentAppBackupVersion
import features.backup.appBackupRestoreWarnings
import features.backup.migrateAppBackup
import features.backup.toAppBackupRouteRule
import features.backup.toAppBackupTrafficConfig
import features.backup.toRouteRule
import features.backup.toTrafficConfigState
import features.config.ConfigProfile
import features.config.ConfigProfileLibraries
import features.config.ConfigProfileLibrary
import features.config.TrafficConfigState
import features.config.withSkipiSettingsInRawConfig
import features.config.withSkipiSettingsReadFromRawConfig
import features.proxy.server.model.PersistedProxyServer
import features.proxy.server.model.decodeProxyServer
import features.proxy.server.model.encodePersistedProxyServer
import features.proxy.server.model.toPersistedProxyServer
import features.subscription.DefaultSubscriptionGroupId
import features.subscription.StoredSubscription
import features.updater.AppUpdateChannel
import features.subscription.StoredSubscriptionMetadata
import features.subscription.SubscriptionProviderLibrary
import platform.DefaultLocalHttpProxyPort
import platform.DefaultLocalSocksPort
import platform.parseLocalProxyAuthMode
import features.backup.customColors
import features.backup.withCustomColors
import data.backup.toBackupSettings

/** Every Desktop store a backup covers, restored or reset together. */
internal data class DesktopUserData(
    val settings: DesktopAppSettings = DesktopAppSettings(),
    val servers: DesktopServerLibrary = DesktopServerLibrary(),
    val subscriptions: SubscriptionProviderLibrary = SubscriptionProviderLibrary(),
    val configs: ConfigProfileLibrary = ConfigProfileLibrary(),
)

internal data class DesktopRestorePreview(
    val userData: DesktopUserData,
    val warnings: List<AppBackupWarning>,
    val backupVersion: Int = CurrentAppBackupVersion,
    val appVersionName: String = "",
    val createdAtMillis: Long = 0L,
) {
    val routeRuleCount: Int get() = userData.settings.routeRules.size
    val serverCount: Int get() = userData.servers.servers.size
    val subscriptionCount: Int get() = userData.subscriptions.subscriptions.size
    val profileCount: Int get() = userData.configs.configs.size
}

private const val AutoBalancerGroupId = -2

/**
 * Restore tunnel and global VPN defaults without touching servers, subscriptions or .conf files.
 * The tunnel settings stored inside each configuration are not reset here.
 */
internal fun DesktopUserData.vpnReset(): DesktopUserData = copy(settings = settings.withVpnSettingsReset())

/** Back to a first run: all user data cleared, while this installation's identity and onboarding stay. */
internal fun DesktopUserData.factoryReset(): DesktopUserData = DesktopUserData(
    settings = DesktopAppSettings().copy(
        installationUuid = settings.installationUuid,
        onboardingCompleted = settings.onboardingCompleted,
    ),
)

/**
 * Desktop stores the manual group as no subscription (null) and subscription ids from 1, whereas
 * the shared backup reserves group id 1 for the built-in manual group. A Desktop subscription
 * that uses id 1 is exported (and so restored) under a fresh id; its servers follow it.
 */
internal fun DesktopUserData.toAppBackupFile(
    createdAtMillis: Long,
    appVersionName: String,
    appVersionCode: Int,
): AppBackupFile {
    val storedSubscriptions = subscriptions.subscriptions
    var nextFreeId = maxOf(
        storedSubscriptions.maxOfOrNull(StoredSubscription::id) ?: 0,
        DefaultSubscriptionGroupId,
    ) + 1
    val exportedIds = storedSubscriptions.associate { subscription ->
        subscription.id to if (subscription.id == DefaultSubscriptionGroupId || subscription.id == AutoBalancerGroupId) {
            nextFreeId++
        } else {
            subscription.id
        }
    }
    val groups = buildList {
        add(AppBackupSubscriptionGroup(id = DefaultSubscriptionGroupId, name = "Default", builtIn = true))
        storedSubscriptions.forEach { add(it.toBackupGroup(exportedIds.getValue(it.id))) }
    }
    val exportedServers = servers.servers.mapNotNull { stored ->
        val decoded = stored.decode().getOrNull() ?: return@mapNotNull null
        val persisted = decoded.toPersistedProxyServer()
        AppBackupProxyServer(
            id = stored.id,
            groupId = when (val subscriptionId = stored.subscriptionId) {
                null -> DefaultSubscriptionGroupId
                AutoBalancerGroupId -> AutoBalancerGroupId
                else -> exportedIds[subscriptionId] ?: DefaultSubscriptionGroupId
            },
            protocol = persisted.protocol,
            payload = persisted.payload,
        )
    }
    return AppBackupFile(
        format = AppBackupFormat,
        version = CurrentAppBackupVersion,
        createdAtMillis = createdAtMillis,
        appVersionName = appVersionName,
        appVersionCode = appVersionCode,
        data = AppBackupData(
            settings = settings.toBackupSettings(selectedServerId = servers.selectedServerId),
            subscriptionGroups = groups,
            proxyServers = exportedServers,
            routeRules = settings.routeRules.map { it.toAppBackupRouteRule() },
            trafficConfigs = configs.configs.map { profile ->
                TrafficConfigState(
                    id = profile.id,
                    name = profile.name,
                    rawConfig = profile.content,
                    sourceUrl = profile.sourceUrl,
                    updateLocked = profile.updateLocked,
                    lastUpdatedAtMillis = profile.lastUpdatedAtMillis,
                ).withSkipiSettingsReadFromRawConfig().toAppBackupTrafficConfig()
            },
            activeTrafficConfigId = configs.selectedConfigId ?: 0,
        ),
    )
}

/** Validates and migrates the backup, then maps it onto Desktop's stores (current identity is kept). */
internal fun AppBackupFile.toDesktopRestorePreview(current: DesktopUserData): DesktopRestorePreview {
    val migrated = migrateAppBackup()
    val data = migrated.data
    val groups = data.subscriptionGroups.filter { !it.builtIn && it.id != DefaultSubscriptionGroupId }
    val groupIds = groups.mapTo(mutableSetOf()) { it.id }

    val restoredServers = data.proxyServers.mapNotNull { backup ->
        val decoded = runCatching {
            PersistedProxyServer(protocol = backup.protocol, payload = backup.payload).decodeProxyServer()
        }.getOrNull() ?: return@mapNotNull null
        val stored = DesktopStoredProxyServer(
            id = backup.id,
            serverJson = decoded.encodePersistedProxyServer(),
            subscriptionId = when {
                backup.groupId == AutoBalancerGroupId -> AutoBalancerGroupId
                backup.groupId in groupIds -> backup.groupId
                else -> null
            },
        )
        stored to decoded
    }
    val selectedServerId = data.settings.selectedProxyServerId
        .takeIf { id -> restoredServers.any { (stored, _) -> stored.id == id } }
        ?: restoredServers.firstOrNull()?.first?.id

    val subscriptions = groups.map { it.toStoredSubscription() }
    val profiles = data.trafficConfigs.map { backup ->
        val state = backup.toTrafficConfigState().withSkipiSettingsInRawConfig()
        ConfigProfile(
            id = state.id,
            name = state.name,
            content = state.rawConfig,
            sourceUrl = state.sourceUrl,
            updateLocked = state.updateLocked,
            lastUpdatedAtMillis = state.lastUpdatedAtMillis,
        )
    }
    val activeConfigId = data.activeTrafficConfigId.takeIf { id -> profiles.any { it.id == id } }

    val userData = DesktopUserData(
        settings = data.settings.toDesktopSettings(current.settings, data),
        servers = DesktopServerLibrary(
            selectedServerId = selectedServerId,
            servers = restoredServers.map { it.first },
        ),
        subscriptions = SubscriptionProviderLibrary(
            subscriptions = subscriptions,
            nextSubscriptionId = (subscriptions.maxOfOrNull(StoredSubscription::id) ?: 0).plus(1).coerceAtLeast(2),
        ),
        configs = ConfigProfileLibraries.normalize(
            ConfigProfileLibrary(selectedConfigId = activeConfigId, configs = profiles),
        ),
    )
    return DesktopRestorePreview(
        userData = userData,
        warnings = appBackupRestoreWarnings(restoredServers.map { (stored, server) -> stored.id to server }),
        backupVersion = migrated.version,
        appVersionName = migrated.appVersionName,
        createdAtMillis = migrated.createdAtMillis,
    )
}

private fun StoredSubscription.toBackupGroup(exportedId: Int) = AppBackupSubscriptionGroup(
    id = exportedId,
    name = name,
    url = url,
    userAgent = userAgent,
    updateInterval = updateInterval,
    hwid = hwid,
    deviceHeaders = deviceHeaders,
    ageSecretKey = ageSecretKey,
    updateViaProxy = updateViaProxy,
    autoOverrideRules = autoOverrideRules,
    enabled = enabled,
    builtIn = false,
    lastUpdatedAtMillis = metadata.lastUpdatedAtMillis,
    profileTitle = metadata.profileTitle.orEmpty(),
    announce = metadata.announce,
    supportUrl = metadata.supportUrl,
    supportEmail = metadata.supportEmail,
    profileWebPageUrl = metadata.profileWebPageUrl,
    announceUrl = metadata.announceUrl,
    trafficUploadBytes = metadata.trafficUploadBytes,
    trafficDownloadBytes = metadata.trafficDownloadBytes,
    trafficTotalBytes = metadata.trafficTotalBytes,
    trafficExpireAtSeconds = metadata.trafficExpireAtSeconds,
    notifyOnExpiry = notifyOnExpiry,
    customExpiryReminders = customExpiryReminders,
    sections = metadata.sections,
    sectionEdits = sectionEdits,
    fallbackUrl = metadata.fallbackUrl,
)

private fun AppBackupSubscriptionGroup.toStoredSubscription() = StoredSubscription(
    id = id,
    url = url,
    userAgent = userAgent,
    name = name,
    metadata = StoredSubscriptionMetadata(
        profileTitle = profileTitle.takeIf(String::isNotBlank),
        announce = announce,
        supportUrl = supportUrl,
        supportEmail = supportEmail,
        profileWebPageUrl = profileWebPageUrl,
        announceUrl = announceUrl,
        trafficUploadBytes = trafficUploadBytes,
        trafficDownloadBytes = trafficDownloadBytes,
        trafficTotalBytes = trafficTotalBytes,
        trafficExpireAtSeconds = trafficExpireAtSeconds,
        lastUpdatedAtMillis = lastUpdatedAtMillis,
        sections = sections,
        fallbackUrl = fallbackUrl,
    ),
    enabled = enabled,
    updateInterval = updateInterval,
    hwid = hwid,
    deviceHeaders = deviceHeaders,
    ageSecretKey = ageSecretKey,
    updateViaProxy = updateViaProxy,
    autoOverrideRules = autoOverrideRules,
    builtIn = false,
    notifyOnExpiry = notifyOnExpiry,
    customExpiryReminders = customExpiryReminders,
    sectionEdits = sectionEdits,
)

/** The shared backup mapper over the shared view of the settings, plus what only Desktop writes. */
private fun DesktopAppSettings.toBackupSettings(selectedServerId: Int?): AppBackupSettings {
    val persisted = toPersistedSettings(DesktopServerLibrary(), DesktopConfigLibrary())
    return persisted.copy(proxy = persisted.proxy.copy(selectedServerId = selectedServerId)).toBackupSettings(
        base = AppBackupSettings(
            appUpdateChannel = appUpdateChannel.id,
            routeDomainStrategy = routeDomainStrategy,
            defaultRouteOutboundTag = defaultRouteOutboundTag,
        ),
    )
}

/** Backup values replace Desktop's mapped fields; everything Android-only is ignored and the install's identity stays. */
private fun AppBackupSettings.toDesktopSettings(current: DesktopAppSettings, data: AppBackupData): DesktopAppSettings {
    val routeRules = data.routeRules.map { it.toRouteRule() }
    return current.copy(
        // Desktop has no system theme: a backup that names it keeps the theme this install has.
        themeMode = desktopThemeModeOfColorMode(colorMode) ?: current.themeMode,
        languageTag = GeneralSettingsValues.languageTagOfMode(languageMode),
        dynamicColors = enableMaterialYou,
        seedIndex = seedIndex,
        customMaterialYouSeed = customMaterialYouSeed,
        customColorsEnabled = enableCustomColors,
        customThemes = customThemes,
        fontFamilyMode = fontFamilyMode,
        // The same checks as the Android restore: a value no screen offers is not applied.
        fontSizeMode = app.modes.normalizeFontSizeMode(fontSizeMode),
        fontWeightMode = fontWeightMode,
        bottomBarSize = bottomBarSize.takeIf { it in app.modes.BottomBarSizeSmall..app.modes.BottomBarSizeLarge },
        classicButtonSize = classicButtonSize.takeIf { it in app.modes.ClassicButtonSizeSmall..app.modes.ClassicButtonSizeGiant },
        backgroundStyle = backgroundStyle,
        backgroundPhotoDimPercent = backgroundPhotoDimPercent,
        backgroundPhotoBlurPercent = backgroundPhotoBlurPercent,
        connectionDisplayMode = connectionDisplayMode,
        enableAllProxyGroup = enableAllProxyGroup,
        confirmDeletion = enableDeletionConfirmation,
        localProxyPortRaw = localProxyPort,
        localProxyPort = localProxyPort.toIntOrNull()?.takeIf { it in 1..65_535 } ?: DefaultLocalSocksPort,
        enableDynamicLocalProxyPort = enableDynamicLocalProxyPort,
        localProxyListenAddress = if (localProxyListenAllInterfaces) ListenAllInterfaces else ListenLoopback,
        enableLocalProxyAuth = enableLocalProxyAuth,
        localProxyUsername = localProxyUsername,
        localProxyPassword = localProxyPassword,
        localProxyAuthMode = parseLocalProxyAuthMode(localProxyAuthMode),
        appUpdateChannelId = AppUpdateChannel.fromId(appUpdateChannel).id,
        autoCheckAppUpdates = autoCheckAppUpdates,
        enableLocalHttpProxy = enableLocalHttpProxy,
        localHttpProxyPort = localHttpProxyPort.toIntOrNull()?.takeIf { it in 1..65_535 } ?: DefaultLocalHttpProxyPort,
        enableLocalHttpProxyAuth = enableLocalHttpProxyAuth,
        localHttpProxyAuthMode = parseLocalProxyAuthMode(localHttpProxyAuthMode),
        localHttpProxyUsername = localHttpProxyUsername,
        localHttpProxyPassword = localHttpProxyPassword,
        enableNetworkAutomation = enableNetworkAutomation,
        enableOnDemandVpn = enableOnDemandVpn,
        networkAutomationRules = networkAutomationRules,
        proxyServerListSort = proxyServerListSort,
        subscriptionPingMode = subscriptionPingMode,
        subscriptionPingUrl = subscriptionPingUrl,
        subscriptionPingTimeoutMillis = subscriptionPingTimeoutMillis,
        subscriptionPingConcurrency = subscriptionPingConcurrency,
        subscriptionUserAgents = subscriptionUserAgents,
        sendDeviceHeaders = enableSubscriptionDeviceHeaders,
        subscriptionFetchTimeoutSeconds = subscriptionFetchTimeoutSeconds.coerceIn(1, 60),
        routeDomainStrategy = routeDomainStrategy,
        defaultRouteOutboundTag = defaultRouteOutboundTag,
        routeRules = routeRules,
        nextRouteRuleId = maxOf(current.nextRouteRuleId, (routeRules.maxOfOrNull { it.id } ?: 0) + 1),
        coreLogLevel = DesktopCoreLogLevels.getOrNull(coreLogLevel) ?: "error",
        enableAccessLog = enableAccessLog,
        logRetentionDays = logRetentionDays.takeIf { it in DesktopLogRetentionDays } ?: DefaultLogRetentionDays,
        enableSniffing = enableSniffing,
        enableSniffingRouteOnly = enableSniffingRouteOnly,
        enableMux = enableMux,
        muxConcurrency = muxConcurrency,
        muxXudpConcurrency = muxXudpConcurrency,
        muxXudpProxyUdp443 = muxXudpProxyUdp443,
        enableFragment = enableFragment,
        fragmentPackets = fragmentPackets,
        fragmentLength = fragmentLength,
        fragmentInterval = fragmentInterval,
        showServerSearch = showServerSearch,
        pinConnectionPanelOnHome = pinConnectionPanelOnHome,
        enableSubscriptionSwipe = enableSubscriptionSwipe,
        hapticsEnabled = enableHaptics,
        classicShowFloatingPowerButton = classicShowFloatingPowerButton,
        floatingButtonX = app.modes.normalizeFloatingButtonFraction(floatingButtonX),
        floatingButtonY = app.modes.normalizeFloatingButtonFraction(floatingButtonY),
        enableSeasonalEvents = enableSeasonalEvents,
        showTunnelMemory = showTunnelMemoryOnHome,
        showTunnelIp = showTunnelIpOnHome,
        maskTunnelIp = maskTunnelIpOnHome,
        enableSubscriptionExpiryNotifications = enableSubscriptionExpiryNotifications,
        subscriptionExpiryReminders = subscriptionExpiryReminders,
        // Whether TUN is switched on and whether the app starts at login are decisions of the
        // machine being restored to, so they are neither exported nor restored.
        enableStrictFullTunnel = enableStrictFullTunnel,
        tunMtu = tunMtu,
        tunVpnDns = tunVpnDns,
        enableVpnLocalDns = enableVpnLocalDns,
        tunIpv4Cidr = tunIpv4Cidr,
        tunIpv6Cidr = tunIpv6Cidr,
        tunTcpKeepAliveInterval = tunTcpKeepAliveInterval,
        tunTcpUserTimeout = tunTcpUserTimeout,
    ).withCustomColors(customColors()).normalized()
}

private const val ListenAllInterfaces = "0.0.0.0"
private const val ListenLoopback = "127.0.0.1"

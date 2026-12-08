// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app

import features.logs.AndroidAppLogSink
import features.logs.AppLog
import android.app.Application
import system.AndroidAppIconFetcher
import features.updater.runtime.updatingAppUpdate
import features.logs.AndroidAccessLogRepository
import features.logs.AndroidCoreLogRepository
import features.logs.AndroidLogcatRepository
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import data.AppSettingsPreferences
import data.AndroidAppStateStore
import features.config.runtime.AndroidTrafficConfigScheduleGateway
import features.config.runtime.TrafficConfigScheduler
import features.config.runtime.reconcileTrafficConfigStates
import features.subscription.runtime.AndroidSubscriptionFetcher
import features.subscription.runtime.AndroidSubscriptionScheduleGateway
import features.subscription.runtime.SubscriptionScheduler
import features.subscription.runtime.reconcile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import features.subscription.SubscriptionExpiryReminder

class SkipiApplication : Application(), SingletonImageLoader.Factory {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    internal val stateStore: AndroidAppStateStore by lazy {
        AndroidAppStateStore.get(applicationContext)
    }
    internal val subscriptionFetcher: AndroidSubscriptionFetcher by lazy {
        AndroidSubscriptionFetcher(applicationContext)
    }
    private val subscriptionScheduler: SubscriptionScheduler by lazy {
        SubscriptionScheduler(AndroidSubscriptionScheduleGateway(applicationContext))
    }
    private val trafficConfigScheduler: TrafficConfigScheduler by lazy {
        TrafficConfigScheduler(trafficConfigScheduleGateway)
    }
    private val trafficConfigScheduleGateway: AndroidTrafficConfigScheduleGateway by lazy {
        AndroidTrafficConfigScheduleGateway(applicationContext)
    }
    internal val appUpdateScheduleGateway: features.updater.runtime.AppUpdateScheduleGateway by lazy {
        features.updater.runtime.AppUpdateScheduleGateway(applicationContext)
    }
    internal val appUpdateCheckCoordinator: features.updater.runtime.AppUpdateCheckCoordinator by lazy {
        features.updater.runtime.AppUpdateCheckCoordinator(applicationContext, stateStore)
    }
    internal val appUpdateDownloadCoordinator: features.updater.runtime.AppUpdateDownloadCoordinator by lazy {
        features.updater.runtime.AppUpdateDownloadCoordinator(applicationContext, stateStore)
    }
    /** When the VPN connection began; process-wide because Home is rebuilt on every visit. */
    internal val connectionClock = app.skipi.app.home.ConnectionClock()
    internal val networkAutomationMonitor: features.networkautomation.engine.NetworkAutomationMonitor by lazy {
        features.networkautomation.engine.NetworkAutomationMonitor(applicationContext, stateStore, appScope)
    }
    internal val proxyWidgetRuntime: features.widgets.ProxyWidgetRuntime by lazy {
        features.widgets.ProxyWidgetRuntime(applicationContext, appScope)
    }

    override fun onCreate() {
        super.onCreate()
        AppLog.install(AndroidAppLogSink)
        // A Quick Settings tile can be the first component that starts this
        // process.  Keep Application.onCreate short so Android can deliver the
        // tile click and the VPN foreground-service request without waiting
        // for Room to deserialize every saved server and group.
        appScope.launch(Dispatchers.IO) {
            initializeRuntime()
        }
    }

    private fun initializeRuntime() {
        // Runs on a background thread: wait for the saved servers and groups before any
        // reconciler looks at them, otherwise an empty list would cancel scheduled work.
        stateStore.awaitReadyBlocking()
        AppSettingsPreferences(applicationContext).getOrCreateSubscriptionHwid()
        // A downloaded update's APK is kept only until it is installed: each is a whole APK.
        runCatching {
            val pending = stateStore.state.value.availableAppUpdate?.takeIf { update ->
                features.updater.AppReleaseVersions.isVersionNewer(
                    currentVersionName = ProjectInfo.VERSION_NAME,
                    currentVersionCode = ProjectInfo.VERSION_CODE,
                    remoteVersionName = update.versionName,
                    remoteVersionCode = update.versionCode,
                )
            }
            features.updater.AppUpdateDownloader.pruneUpdateFiles(applicationContext, keep = pending)
        }.onFailure { error -> features.logs.AppLog.warn("AppUpdate", "Could not delete old update files", error) }
        val retentionDays = stateStore.state.value.logRetentionDays
        AndroidLogcatRepository.initialize(applicationContext, retentionDays)
        AndroidCoreLogRepository.initialize(applicationContext, retentionDays)
        AndroidAccessLogRepository.initialize(applicationContext, retentionDays)
        appScope.launch {
            features.logs.runLogRetention(
                repositories = listOf(AndroidLogcatRepository, AndroidCoreLogRepository, AndroidAccessLogRepository),
                retentionDays = { stateStore.state.value.logRetentionDays },
            )
        }
        networkAutomationMonitor.start()
        proxyWidgetRuntime.start()
        appScope.launch {
            stateStore.state
                .map { state -> state.proxyRunning }
                .distinctUntilChanged()
                .collect { running -> connectionClock.update(running) }
        }
        appScope.launch {
            stateStore.state
                .map { state ->
                    state.subscriptionGroups.map { group ->
                        SubscriptionScheduleKey(
                            id = group.id,
                            url = group.url,
                            interval = group.updateInterval,
                            enabled = group.enabled,
                        )
                    }
                }
                .distinctUntilChanged()
                .collect {
                    subscriptionScheduler.reconcile(stateStore.state.value.subscriptionGroups)
                }
        }
        appScope.launch {
            stateStore.state
                .map { state ->
                    state.trafficConfigs.map { config ->
                        TrafficConfigScheduleKey(
                            id = config.id,
                            sourceUrl = config.sourceUrl,
                            updateLocked = config.updateLocked,
                            autoUpdate = config.autoUpdate,
                            updateInterval = config.updateInterval,
                            geoAutoUpdate = config.resourceSettings.autoUpdate,
                            geoUpdateInterval = config.resourceSettings.updateInterval,
                        )
                    }
                }
                .distinctUntilChanged()
                .collect {
                    trafficConfigScheduler.reconcileTrafficConfigStates(stateStore.state.value.trafficConfigs)
                }
        }
        // A provider routing profile only matches traffic once its geoip/geosite
        // files are downloaded; the periodic worker may be hours away, so refresh
        // the active profile's resources as soon as its geo source changes.
        appScope.launch {
            stateStore.state
                .map { state ->
                    val active = state.activeTrafficConfig()
                    Triple(
                        active?.id ?: 0,
                        active?.resourceSettings?.customGeoIpUrl.orEmpty(),
                        active?.resourceSettings?.customGeoSiteUrl.orEmpty(),
                    )
                }
                .distinctUntilChanged()
                .drop(1)
                .collect { (configId, _, _) ->
                    if (configId > 0) {
                        trafficConfigScheduleGateway.enqueueGeoOnce(configId)
                    }
                }
        }
        if (features.updater.SelfUpdateEnabled) {
            startSelfUpdate()
        } else {
            features.updater.runtime.retireSelfUpdate(stateStore, appUpdateScheduleGateway::cancelAll)
        }
        appScope.launch {
            stateStore.state
                .map { state ->
                    SubscriptionExpiryStateKey(
                        enabled = state.enableSubscriptionExpiryNotifications,
                        globalReminders = state.subscriptionExpiryReminders,
                        groups = state.subscriptionGroups.map {
                            SubscriptionExpiryGroupKey(
                                id = it.id,
                                enabled = it.enabled,
                                notify = it.notifyOnExpiry,
                                expire = it.trafficExpireAtSeconds,
                                customReminders = it.customExpiryReminders,
                            )
                        },
                    )
                }
                .distinctUntilChanged()
                .collect {
                    val currentState = stateStore.state.value
                    features.subscription.notification.SubscriptionExpiryNotifier.checkAndNotify(applicationContext, currentState)
                    features.subscription.notification.SubscriptionExpiryScheduler.schedule(applicationContext, currentState)
                }
        }
    }

    private fun startSelfUpdate() {
        features.updater.AppUpdateNotifier.createChannel(applicationContext)
        appUpdateDownloadCoordinator.restorePendingDownload()
        val cachedUpdate = stateStore.state.value.availableAppUpdate
        if (cachedUpdate != null && !features.updater.AppReleaseVersions.isVersionNewer(
                currentVersionName = ProjectInfo.VERSION_NAME,
                currentVersionCode = ProjectInfo.VERSION_CODE,
                remoteVersionName = cachedUpdate.versionName,
                remoteVersionCode = cachedUpdate.versionCode,
            )
        ) {
            stateStore.update { it.updatingAppUpdate { cleared() } }
        }
        appScope.launch {
            stateStore.state
                .map { it.autoCheckAppUpdates to it.appUpdateChannel }
                .distinctUntilChanged()
                .collect { (autoCheck, channel) ->
                    appUpdateScheduleGateway.schedulePeriodicCheck(autoCheck)
                    if (autoCheck) {
                        // Application may be created by a tile, receiver or
                        // widget. Queue at most one TTL-gated WorkManager job;
                        // never perform a network request on every process
                        // start.
                        appUpdateScheduleGateway.enqueueAutomaticCheckIfDue(channel)
                    }
                }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(AndroidAppIconFetcher.Factory(this@SkipiApplication))
                add(AndroidAppIconFetcher.CacheKeyer())
            }
            .build()
    }

    private data class SubscriptionScheduleKey(
        val id: Int,
        val url: String,
        val interval: String,
        val enabled: Boolean,
    )

    private data class SubscriptionExpiryStateKey(
        val enabled: Boolean,
        val globalReminders: List<features.subscription.SubscriptionExpiryReminder>,
        val groups: List<SubscriptionExpiryGroupKey>,
    )

    private data class SubscriptionExpiryGroupKey(
        val id: Int,
        val enabled: Boolean,
        val notify: Boolean,
        val expire: Long,
        val customReminders: List<features.subscription.SubscriptionExpiryReminder>?,
    )

    private data class TrafficConfigScheduleKey(
        val id: Int,
        val sourceUrl: String,
        val updateLocked: Boolean,
        val autoUpdate: Boolean,
        val updateInterval: String,
        val geoAutoUpdate: Boolean,
        val geoUpdateInterval: String,
    )
}

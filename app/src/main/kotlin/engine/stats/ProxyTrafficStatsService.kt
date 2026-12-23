// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import app.MaxTrafficStatsNotificationRefreshIntervalSeconds
import app.MinTrafficStatsNotificationRefreshIntervalSeconds
import app.R
import app.activeTunnelTargetDisplayName
import data.AndroidAppStateStore
import engine.proxy.AndroidProxyEngine
import engine.proxy.StrategyGroupActiveMemberStore
import engine.proxy.strategyGroupMemberIdForOutbound
import engine.vpn.SkipiVpnService
import engine.vpn.VpnForegroundNotification
import features.logs.AppLog
import features.proxy.server.usecase.ProxyServiceResult
import features.proxy.server.usecase.ProxyServiceUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale
import kotlin.math.abs

class ProxyTrafficStatsService : Service() {
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.IO)
    private val notificationManager by lazy { getSystemService(NotificationManager::class.java) }
    private val powerManager by lazy { getSystemService(PowerManager::class.java) }
    private val stateStore by lazy { AndroidAppStateStore.get(applicationContext) }
    private val contentIntent by lazy {
        packageManager.getLaunchIntentForPackage(packageName)?.let { intent ->
            PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
    private val pauseIntent by lazy {
        PendingIntent.getService(
            this,
            PauseRequestCode,
            Intent(this, ProxyTrafficStatsService::class.java).setAction(ActionPause),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
    private val resumeIntent by lazy {
        PendingIntent.getService(
            this,
            ResumeRequestCode,
            Intent(this, ProxyTrafficStatsService::class.java).setAction(ActionResume),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
    private val disconnectIntent by lazy {
        PendingIntent.getService(
            this,
            DisconnectRequestCode,
            Intent(this, ProxyTrafficStatsService::class.java).setAction(ActionDisconnect),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
    private val notificationProxyEngine by lazy {
        AndroidProxyEngine(applicationContext, requestVpnPermission = { false })
    }
    private val notificationProxyServiceUseCase by lazy {
        ProxyServiceUseCase(notificationProxyEngine)
    }
    /**
     * Guards the runtime, its sample and the notification: the polling job publishes from an IO thread while the
     * notification actions and the screen receiver change the same state on the main thread.
     */
    private val stateLock = Any()
    private var pollingJob: Job? = null
    private var activeRuntime: ProxyTrafficStatsRuntime? = null
    private var accumulator = XrayTrafficSessionAccumulator()
    private var latestSample = EmptyTrafficSample
    private var activeOutboundTag: String? = null
    private var activeTargetName = ""
    private var lastSampleAtElapsedRealtime = 0L
    private var lastNotificationPublishedAtElapsedRealtime = 0L
    @Volatile
    private var resumeInProgress = false
    @Volatile
    private var pauseStopJob: Job? = null
    private var isScreenInteractive = true
    private var ownsForegroundNotification = false

    /** Whether the shown notification carries traffic numbers; with them off it only keeps the tunnel's buttons. */
    private var showingStats = true
    private val statsEnabled: Boolean get() = stateStore.state.value.enableTrafficStatsNotification

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    synchronized(stateLock) {
                        isScreenInteractive = true
                        val runtime = activeRuntime
                        if (runtime != null && !runtime.paused) {
                            publishNotification(runtime, latestSample)
                            // The first sample read with the screen on replaces the old numbers at once.
                            lastNotificationPublishedAtElapsedRealtime = 0L
                        }
                    }
                    CoreTrafficStatsSampler.onScreenTurnedOn()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    synchronized(stateLock) { isScreenInteractive = false }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        VpnForegroundNotification.ensureChannel(this, notificationManager)
        isScreenInteractive = powerManager?.isInteractive ?: true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(
            this,
            screenStateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ActionStop) {
            stopStats()
            return START_NOT_STICKY
        }
        if (intent?.action == ActionPause) {
            pauseVpn()
            return START_STICKY
        }
        if (intent?.action == ActionResume) {
            resumeVpn()
            return START_STICKY
        }
        if (intent?.action == ActionDisconnect) {
            disconnectVpn()
            return START_NOT_STICKY
        }

        // The engine starts the service for a tunnel it has just seen running. A restart by the system only has
        // what was stored before the process died.
        return synchronized(stateLock) { showStoredRuntime(requestedByEngine = intent?.action == ActionStart) }
    }

    private fun showStoredRuntime(requestedByEngine: Boolean): Int {
        val runtime = ProxyTrafficStatsRuntimeStore.read(this)
        if (runtime == null) {
            // The paused-state start came through startForegroundService(), which must be answered with
            // startForeground() even when there is nothing left to show; stopStats() then removes it again.
            answerForegroundStartRequest()
            stopStats()
            return START_NOT_STICKY
        }

        if (!requestedByEngine && !runtime.paused && !SkipiVpnService.isRunning()) {
            stopStats()
            return START_NOT_STICKY
        }

        val stats = statsEnabled
        if (runtime == activeRuntime && stats == showingStats && (runtime.paused || !stats || pollingJob?.isActive == true)) {
            return START_STICKY
        }
        if (runtime != activeRuntime) {
            accumulator = XrayTrafficSessionAccumulator()
            latestSample = EmptyTrafficSample
            activeOutboundTag = null
            activeTargetName = runtime.serverName
            lastSampleAtElapsedRealtime = 0L
            lastNotificationPublishedAtElapsedRealtime = 0L
        }
        activeRuntime = runtime
        showingStats = stats
        startStats(runtime)
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenStateReceiver) }
        synchronized(stateLock) {
            pollingJob?.cancel()
            pollingJob = null
            if (ownsForegroundNotification) {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                ownsForegroundNotification = false
            }
            activeRuntime = null
            latestSample = EmptyTrafficSample
        }
        resumeInProgress = false
        pauseStopJob = null
        serviceJob.cancel()
        super.onDestroy()
    }

    private fun startStats(runtime: ProxyTrafficStatsRuntime) {
        pollingJob?.cancel()
        if (!publishNotification(runtime, EmptyTrafficSample)) {
            if (runtime.paused) stopStats()
            return
        }
        lastNotificationPublishedAtElapsedRealtime = SystemClock.elapsedRealtime()

        // Without statistics nothing is sampled: the system's own timer counts the connection time.
        if (runtime.paused || !showingStats) return

        val sessionAccumulator = accumulator
        pollingJob = serviceScope.launch {
            CoreTrafficStatsSampler.acquire(
                context = applicationContext,
                requestedRefreshIntervalMillis = notificationRefreshIntervalMillis(),
            ).use { samplerLease ->
                launch {
                    stateStore.state
                        .map { state ->
                            trafficStatsNotificationRefreshIntervalMillis(
                                state.trafficStatsNotificationRefreshIntervalSeconds,
                            )
                        }
                        .distinctUntilChanged()
                        .collect { refreshIntervalMillis ->
                            samplerLease.updateRequestedRefreshIntervalMillis(refreshIntervalMillis)
                        }
                }
                CoreTrafficStatsSampler.samples.collect { sharedSample ->
                    synchronized(stateLock) {
                        if (sharedSample == null || sharedSample.runtime != activeRuntime) return@synchronized

                        val now = sharedSample.sampledAtElapsedRealtime
                        val previousSampleAt = lastSampleAtElapsedRealtime
                            .takeIf { value -> value > 0L }
                            ?: runtime.startedAtElapsedRealtime
                        val elapsedMillis = (now - previousSampleAt).coerceAtLeast(1_000L)
                        lastSampleAtElapsedRealtime = now

                        val previousActiveTag = activeOutboundTag
                        sharedSample.activeOutboundTag?.let { tag ->
                            activeOutboundTag = tag
                        }
                        val activeTargetChanged = activeOutboundTag != previousActiveTag
                        if (activeTargetChanged && activeOutboundTag != null) {
                            stateStore.state.value
                                .strategyGroupMemberIdForOutbound(
                                    strategyGroupId = runtime.selectedServerId,
                                    outboundTag = activeOutboundTag.orEmpty(),
                                )
                                ?.let { memberId ->
                                    // The shared sample is based on Xray's actual
                                    // per-outbound byte counters, so it is safe to
                                    // reuse this member on the next startup.
                                    StrategyGroupActiveMemberStore.record(
                                        context = applicationContext,
                                        strategyGroupId = runtime.selectedServerId,
                                        memberId = memberId,
                                    )
                                }
                        }
                        if (activeTargetChanged) {
                            activeTargetName = resolveActiveTargetName(runtime)
                        }

                        latestSample = sessionAccumulator.record(sharedSample.inboundDelta, elapsedMillis)
                        if (
                            shouldPublishTrafficNotification(
                                lastPublishedAtElapsedRealtime = lastNotificationPublishedAtElapsedRealtime,
                                nowElapsedRealtime = now,
                                activeTargetChanged = activeTargetChanged,
                                refreshIntervalMillis = notificationRefreshIntervalMillis(),
                                screenInteractive = isScreenInteractive,
                            )
                        ) {
                            publishNotification(runtime, latestSample)
                            lastNotificationPublishedAtElapsedRealtime = now
                        }
                    }
                }
            }
        }
    }

    private fun answerForegroundStartRequest() {
        if (ownsForegroundNotification) return
        runCatching {
            VpnForegroundNotification.ensureChannel(this, notificationManager)
            startForegroundCompat(
                notificationBuilder()
                    .setSmallIcon(R.drawable.ic_qs_proxy)
                    .setContentTitle(getString(R.string.app_name))
                    .setOngoing(true)
                    .setLocalOnly(true)
                    .setShowWhen(false)
                    .build(),
            )
            ownsForegroundNotification = true
        }.onFailure { error ->
            AppLog.warn(LogTag, "Could not answer the traffic stats foreground start request", error)
        }
    }

    private fun stopStats(): Unit = synchronized(stateLock) {
        pollingJob?.cancel()
        pollingJob = null
        activeRuntime = null
        accumulator = XrayTrafficSessionAccumulator()
        latestSample = EmptyTrafficSample
        activeOutboundTag = null
        activeTargetName = ""
        lastSampleAtElapsedRealtime = 0L
        lastNotificationPublishedAtElapsedRealtime = 0L
        resumeInProgress = false
        if (ownsForegroundNotification) {
            runCatching {
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
            ownsForegroundNotification = false
        } else if (!SkipiVpnService.isRunning()) {
            notificationManager.cancel(VpnForegroundNotification.NotificationId)
        }
        stopSelf()
    }

    /** Pausing stops only the VPN tunnel; this foreground notification stays actionable. */
    private fun pauseVpn() {
        val runtime = activeRuntime ?: ProxyTrafficStatsRuntimeStore.read(this) ?: return
        if (runtime.paused) return
        val pausedRuntime = runtime.copy(
            paused = true,
            pausedAtElapsedRealtime = SystemClock.elapsedRealtime(),
        )
        val paused = synchronized(stateLock) {
            val published = publishNotification(pausedRuntime, latestSample, forceForeground = true)
            if (published) {
                pollingJob?.cancel()
                pollingJob = null
                activeRuntime = pausedRuntime
            }
            published
        }
        if (!paused) return
        ProxyTrafficStatsRuntimeStore.write(applicationContext, pausedRuntime)
        val stopJob = serviceScope.launch {
            SkipiVpnService.stop(applicationContext, keepForegroundNotification = true)
        }
        pauseStopJob = stopJob
        stopJob.invokeOnCompletion {
            if (pauseStopJob === stopJob) {
                pauseStopJob = null
            }
        }
        stateStore.update { state -> state.copy(proxyRunning = false) }
    }

    /** Starts the selected VPN again through the same engine path as the main UI. */
    private fun resumeVpn() {
        if (resumeInProgress) return
        val runtime = activeRuntime ?: ProxyTrafficStatsRuntimeStore.read(this) ?: return
        if (!runtime.paused) return
        resumeInProgress = true
        serviceScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            try {
                // A tap immediately after Pause used to race the asynchronous
                // VPN stop. Waiting for that exact job and starting directly
                // prevents an accidental second stop and its timeout delay.
                pauseStopJob?.join()
                val stoppedAt = SystemClock.elapsedRealtime()
                AppLog.info(
                    LogTag,
                    "Notification resume: previous stop waited ${stoppedAt - startedAt}ms",
                )
                stateStore.awaitReady()
                val state = stateStore.state.value
                val selectedServer = state.proxyServers.firstOrNull { server ->
                    server.id == state.selectedProxyServerId
                }
                when (val result = notificationProxyServiceUseCase.start(state, selectedServer)) {
                    is ProxyServiceResult.Success -> {
                        AppLog.info(
                            LogTag,
                            "Notification resume: VPN started in ${SystemClock.elapsedRealtime() - startedAt}ms",
                        )
                        stateStore.update { current ->
                            current.copy(
                                proxyRunning = result.proxyRunning,
                                localProxyPort = result.appState?.localProxyPort ?: current.localProxyPort,
                            )
                        }
                    }

                    ProxyServiceResult.MissingServer -> {
                        AppLog.warn(LogTag, "Cannot resume VPN from notification: selected server is missing")
                    }

                    is ProxyServiceResult.Failed -> {
                        AppLog.warn(LogTag, "Cannot resume VPN from notification", result.error)
                    }
                }
            } finally {
                resumeInProgress = false
            }
        }
    }

    /** Completely disconnects the VPN and removes the persistent notification. */
    private fun disconnectVpn() {
        serviceScope.launch {
            SkipiVpnService.stop(applicationContext)
        }
        stateStore.update { state -> state.copy(proxyRunning = false) }
        ProxyTrafficStatsRuntimeStore.clear(applicationContext)
        stopStats()
    }

    private fun resolveActiveTargetName(runtime: ProxyTrafficStatsRuntime): String {
        return stateStore.state.value.activeTunnelTargetDisplayName(
            runtime = runtime,
            activeOutboundTag = activeOutboundTag,
            directName = getString(R.string.routing_outbound_direct),
            blockName = getString(R.string.routing_outbound_block),
        ).takeUnless { name -> name == "—" }
            ?: runtime.serverName
    }

    private fun notificationRefreshIntervalMillis(): Long {
        return trafficStatsNotificationRefreshIntervalMillis(
            stateStore.state.value.trafficStatsNotificationRefreshIntervalSeconds,
        )
    }

    private fun buildNotification(
        runtime: ProxyTrafficStatsRuntime,
        sample: XrayTrafficSessionSample,
    ): Notification {
        val speedText = getString(
            R.string.proxy_traffic_stats_notification_speed,
            sample.speedBytesPerSecond.uplink.toTrafficSpeedString(),
            sample.speedBytesPerSecond.downlink.toTrafficSpeedString(),
        )
        val totalText = getString(
            R.string.proxy_traffic_stats_notification_total,
            sample.totalBytes.uplink.toTrafficSizeString(),
            sample.totalBytes.downlink.toTrafficSizeString(),
        )
        val durationText = getString(
            R.string.proxy_traffic_stats_notification_duration,
            connectionDurationString(runtime),
        )
        val pausedText = getString(R.string.proxy_traffic_stats_notification_paused)
        if (!showingStats) return buildNotificationWithoutStats(runtime, pausedText)
        val contentText = if (runtime.paused) pausedText else speedText
        val expandedText = if (runtime.paused) {
            "$pausedText\n$durationText\n$totalText"
        } else {
            "$speedText\n$totalText"
        }
        val builder = notificationBuilder()
            .setSmallIcon(R.drawable.ic_qs_proxy)
            .setContentTitle(activeTargetName.ifBlank { runtime.serverName }.ifBlank { getString(R.string.app_name) })
            .setContentText(contentText)
            .setStyle(Notification.BigTextStyle().bigText(expandedText))
            .setContentIntent(contentIntent)
            .addAction(pauseOrResumeAction(runtime))
            .addAction(disconnectAction())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setCategory(Notification.CATEGORY_STATUS)
        return builder.withConnectionTimer(runtime).build()
    }

    /** The tunnel's buttons without traffic numbers: "running" with a live timer, or "paused". */
    private fun buildNotificationWithoutStats(runtime: ProxyTrafficStatsRuntime, pausedText: String): Notification {
        val builder = notificationBuilder()
            .setSmallIcon(R.drawable.ic_qs_proxy)
            .setContentTitle(activeTargetName.ifBlank { runtime.serverName }.ifBlank { getString(R.string.app_name) })
            .setContentText(if (runtime.paused) pausedText else getString(R.string.quick_settings_tile_running))
            .setContentIntent(contentIntent)
            .addAction(pauseOrResumeAction(runtime))
            .addAction(disconnectAction())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setCategory(Notification.CATEGORY_STATUS)
        return builder.withConnectionTimer(runtime).build()
    }

    /** A running tunnel is timed by the system's own timer, so a second passing is not a reason to redraw. */
    private fun Notification.Builder.withConnectionTimer(runtime: ProxyTrafficStatsRuntime): Notification.Builder {
        if (runtime.paused) return setShowWhen(false)
        val connectedFor = (SystemClock.elapsedRealtime() - runtime.startedAtElapsedRealtime).coerceAtLeast(0L)
        return setShowWhen(true).setUsesChronometer(true).setWhen(System.currentTimeMillis() - connectedFor)
    }

    /**
     * Whether the notification on screen already says this. It is asked of the system rather than remembered: the
     * VPN service posts its own notification under the same id, and the user may swipe it away.
     */
    private fun isAlreadyShown(notification: Notification): Boolean = runCatching {
        notificationManager.activeNotifications
            .firstOrNull { it.id == VpnForegroundNotification.NotificationId && it.tag == null }
            ?.notification
            ?.showsSameAs(notification) == true
    }.getOrDefault(false)

    private fun pauseOrResumeAction(runtime: ProxyTrafficStatsRuntime): Notification.Action = if (runtime.paused) {
        Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_qs_proxy),
            getString(R.string.proxy_traffic_stats_notification_resume),
            resumeIntent,
        ).build()
    } else {
        Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_qs_proxy),
            getString(R.string.proxy_traffic_stats_notification_pause),
            pauseIntent,
        ).build()
    }

    private fun disconnectAction(): Notification.Action = Notification.Action.Builder(
        Icon.createWithResource(this, R.drawable.ic_qs_proxy),
        getString(R.string.proxy_traffic_stats_notification_disconnect),
        disconnectIntent,
    ).build()

    @Suppress("DEPRECATION")
    private fun notificationBuilder(): Notification.Builder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, VpnForegroundNotification.ChannelId)
        } else {
            Notification.Builder(this)
        }
    }

    private fun publishNotification(
        runtime: ProxyTrafficStatsRuntime,
        sample: XrayTrafficSessionSample,
        forceForeground: Boolean = runtime.paused,
    ): Boolean = synchronized(stateLock) {
        // A sample taken before Pause or Stop must not replace what is shown now.
        if (!forceForeground && runtime !== activeRuntime) return@synchronized false
        val notification = buildNotification(runtime, sample)
        if (forceForeground) {
            return@synchronized runCatching {
                startForegroundCompat(notification)
                ownsForegroundNotification = true
            }.onFailure { error ->
                AppLog.warn(LogTag, "Failed to promote paused traffic notification", error)
            }.isSuccess
        }
        if (ownsForegroundNotification) {
            stopForeground(STOP_FOREGROUND_DETACH)
            ownsForegroundNotification = false
        }
        if (!isAlreadyShown(notification)) {
            notificationManager.notify(VpnForegroundNotification.NotificationId, notification)
        }
        true
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                VpnForegroundNotification.NotificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(VpnForegroundNotification.NotificationId, notification)
        }
    }

    companion object {
        internal fun reconcile(context: Context, runtime: ProxyTrafficStatsRuntime?) {
            if (runtime == null) {
                stop(context)
            } else {
                start(context, runtime)
            }
        }

        internal fun start(
            context: Context,
            runtime: ProxyTrafficStatsRuntime,
        ) {
            val appContext = context.applicationContext
            ProxyTrafficStatsRuntimeStore.write(appContext, runtime)
            val startIntent = Intent(appContext, ProxyTrafficStatsService::class.java)
                .setAction(ActionStart)
            runCatching {
                if (runtime.paused) {
                    ContextCompat.startForegroundService(appContext, startIntent)
                } else {
                    appContext.startService(startIntent)
                }
            }.onFailure { error ->
                AppLog.warn(LogTag, "Failed to request traffic stats service start", error)
            }
        }

        internal fun stop(context: Context) {
            val appContext = context.applicationContext
            appContext.stopService(Intent(appContext, ProxyTrafficStatsService::class.java))
        }
    }
}

private fun Notification.showsSameAs(other: Notification): Boolean {
    fun Notification.content() = listOf(
        extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
        extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER).toString(),
    ) + actions.orEmpty().map { it.title?.toString() }
    if (content() != other.content()) return false
    // The timer's origin is rebuilt from two clocks each time and jitters by milliseconds.
    return !extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) || abs(`when` - other.`when`) < 1_000L
}

internal fun shouldPublishTrafficNotification(
    lastPublishedAtElapsedRealtime: Long,
    nowElapsedRealtime: Long,
    activeTargetChanged: Boolean,
    refreshIntervalMillis: Long,
    screenInteractive: Boolean = true,
): Boolean {
    // A screen that is off shows nothing; the screen-on receiver publishes right away.
    if (!screenInteractive) return false
    return activeTargetChanged ||
        lastPublishedAtElapsedRealtime == 0L ||
        nowElapsedRealtime - lastPublishedAtElapsedRealtime >= refreshIntervalMillis.coerceAtLeast(1_000L)
}

internal fun trafficStatsNotificationRefreshIntervalMillis(refreshIntervalSeconds: Int): Long {
    return refreshIntervalSeconds.coerceIn(
        MinTrafficStatsNotificationRefreshIntervalSeconds,
        MaxTrafficStatsNotificationRefreshIntervalSeconds,
    ).toLong() * 1_000L
}

private fun connectionDurationString(runtime: ProxyTrafficStatsRuntime): String {
    val now = runtime.pausedAtElapsedRealtime
        .takeIf { value -> runtime.paused && value > 0L }
        ?: SystemClock.elapsedRealtime()
    val elapsedSeconds = ((now - runtime.startedAtElapsedRealtime).coerceAtLeast(0L) / 1_000L)
    val hours = elapsedSeconds / 3_600L
    val minutes = (elapsedSeconds % 3_600L) / 60L
    val seconds = elapsedSeconds % 60L
    return String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
}

private const val LogTag = "ProxyTrafficStats"
private const val ActionStart = "app.action.START_PROXY_TRAFFIC_STATS"
private const val ActionStop = "app.action.STOP_PROXY_TRAFFIC_STATS"
private const val ActionPause = "app.action.PAUSE_PROXY_FROM_NOTIFICATION"
private const val ActionResume = "app.action.RESUME_PROXY_FROM_NOTIFICATION"
private const val ActionDisconnect = "app.action.DISCONNECT_PROXY_FROM_NOTIFICATION"
private const val PauseRequestCode = 3002
private const val ResumeRequestCode = 3003
private const val DisconnectRequestCode = 3004
private val EmptyTrafficSample = XrayTrafficSessionSample(
    speedBytesPerSecond = XrayTrafficBytes(),
    totalBytes = XrayTrafficBytes(),
)

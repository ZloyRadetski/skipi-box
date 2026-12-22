// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import engine.xray.configFingerprint
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.ProxyInfo
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import app.R
import app.effects.resolveActiveNetworkConfig
import app.modes.RunModeVpnService
import app.withActiveTrafficConfigApplied
import data.AndroidAppStateStore
import app.modes.ProxyAppListModeBlacklist
import app.modes.ProxyAppListModeGlobal
import app.modes.ProxyAppListModeWhitelist
import engine.proxy.LocalProxyLoopbackAddress
import engine.proxy.LocalProxyRuntime
import engine.proxy.ProxyEngineStartRequest
import engine.proxy.withResolvedDynamicLocalProxyPort
import engine.stats.ProxyTrafficStatsRuntimeStore
import engine.stats.ProxyTrafficStatsService
import features.quicksettings.ProxyQuickSettingsTileService
import engine.xray.clearCoreLogs
import engine.xray.startCoreLogTailers
import engine.xray.stopCoreLogTailers
import features.logs.AndroidAccessLogRepository
import features.logs.AppLog
import features.logs.ConnectionAccessLogFeed
import features.logs.CoreLogFileTailer
import ui.feedback.AppHapticFeedback
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import system.getInstalledApplicationsCompat
import utils.runCatchingCancellable
import utils.toTrimmedNonEmptyDistinctList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds
import app.activeTrafficConfig
import features.resources.resourceFileScope
import features.resources.runtime.installProfileGeoFiles

@SuppressLint("VpnServicePolicy")
class SkipiVpnService : VpnService() {
    private var tunFileDescriptor: ParcelFileDescriptor? = null
    private var coreLogTailers: List<CoreLogFileTailer> = emptyList()
    private var connectionAccessLogJob: Job? = null
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.IO)
    private val networkHandoverLock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateStore by lazy { AndroidAppStateStore.get(applicationContext) }
    private val notificationManager by lazy { getSystemService(NotificationManager::class.java) }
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
    private var wakeLock: PowerManager.WakeLock? = null
    private var currentConfig: VpnServiceStartConfig? = null
    @Volatile
    private var networkHandoverCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var multilink: AndroidMultilink? = null
    private var pendingNetworkHandover: PendingNetworkHandover? = null
    private val physicalNetworkHandoverTracker = PhysicalNetworkHandoverTracker<Network>()
    private val underlyingNetworkTracker = UnderlyingNetworkTracker<Network>()

    /** Failed handover recoveries in a row on the current network, and the earliest time to try again (elapsed realtime). */
    private var handoverRecoveryFailures = 0
    private var handoverRetryNotBefore = 0L
    @Volatile
    private var ownsForegroundNotification = false
    private val nativeHealth = NativeRuntimeHealth.Process
    private val boundedSteps = BoundedNativeSteps(nativeHealth) { message, error ->
        AppLog.warn(LogTag, message, error)
    }
    private val emergencyMarker by lazy { EmergencyStopMarkers.of(applicationContext) }

    /**
     * A normal stop that is still running after the timeout gets an
     * "Emergency stop" button on the VPN notification; it disappears with the
     * notification when the stop completes.
     */
    private val stopWatchdog = StopWatchdog(
        onHung = { showStopStuckNotification() },
        onCleared = {
            if (!ownsForegroundNotification) notificationManager.cancel(VpnForegroundNotification.NotificationId)
        },
    )

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == SkipiVpnServiceIntents.ACTION_EMERGENCY_STOP) {
            handleEmergencyStop()
            return Service.START_NOT_STICKY
        }
        val operationId = intent?.vpnServiceOperationId()
        if (operationId == null) {
            if (isSystemManagedVpnStart(action)) {
                startSystemManagedVpn(startId)
                return Service.START_STICKY
            }
            AppLog.warn(LogTag, "Ignoring VPN service request without an operation id: action=$action")
            if (action == SkipiVpnServiceIntents.ACTION_START) {
                answerForegroundStartThenStop(startId)
            }
            return Service.START_NOT_STICKY
        }

        when (action) {
            SkipiVpnServiceIntents.ACTION_STOP -> {
                val keepForegroundNotification = intent.keepVpnForegroundNotification()
                serviceScope.launch {
                    var handled = false
                    try {
                        operationMutex.withLock {
                            if (!isLatestOperation(operationId)) return@withLock
                            stopVpn(
                                notificationDisposition = if (keepForegroundNotification) {
                                    ForegroundNotificationDisposition.Detach
                                } else {
                                    ForegroundNotificationDisposition.Remove
                                },
                            )
                            handled = true
                        }
                    } finally {
                        completeStop(operationId)
                        if (handled && isLatestOperation(operationId)) {
                            stopSelfOnMain(startId)
                        }
                    }
                }
            }

            SkipiVpnServiceIntents.ACTION_START -> {
                features.proxy.server.usecase.ProxyServerLatencyTracker.cancelAll()
                val config = VpnServiceStartConfigStore.take(operationId)
                if (config == null) {
                    val error = IllegalStateException(getString(R.string.error_vpn_start_config_missing))
                    if (isLatestOperation(operationId)) {
                        completeStart(operationId, Result.failure(error))
                    }
                    answerForegroundStartThenStop(startId)
                    return Service.START_NOT_STICKY
                }
                if (!isLatestOperation(operationId)) {
                    answerForegroundStartThenStop(startId)
                    return Service.START_NOT_STICKY
                }
                runCatching {
                    promoteVpnForeground(config, connecting = true)
                }.onFailure { error ->
                    AppLog.error(LogTag, "Failed to enter foreground before VPN start", error)
                    completeStart(operationId, Result.failure(error))
                    stopSelfOnMain(startId)
                    return Service.START_NOT_STICKY
                }
                serviceScope.launch {
                    var failed = false
                    operationMutex.withLock startLock@{
                        if (!isLatestOperation(operationId)) return@startLock
                        runCatchingCancellable {
                            startVpn(config)
                        }.onSuccess {
                            if (isLatestOperation(operationId)) {
                                completeStart(operationId, Result.success(Unit))
                            } else {
                                // The caller timed out or explicitly stopped
                                // while core startup was in progress. Never
                                // leave a late, unowned tunnel running.
                                stopVpn(ForegroundNotificationDisposition.Remove)
                            }
                        }.onFailure { error ->
                            AppLog.error(LogTag, "Failed to start VPN Service", error)
                            triggerHapticFeedback { vpnError() }
                            stopVpn(
                                notificationDisposition = ForegroundNotificationDisposition.Remove,
                            )
                            if (isLatestOperation(operationId)) {
                                completeStart(operationId, Result.failure(error))
                                failed = true
                            }
                        }
                    }
                    if (failed && isLatestOperation(operationId)) {
                        stopSelfOnMain(startId)
                    }
                }
            }
        }
        return Service.START_NOT_STICKY
    }

    /**
     * Android starts an Always-on VPN without the private operation marker used
     * by manual controls. Restore the last saved tunnel configuration instead
     * of treating that system request as invalid.
     */
    private fun startSystemManagedVpn(startId: Int) {
        if (emergencyMarker.suppressSystemManagedStart()) {
            AppLog.info(LogTag, "Ignoring a system-managed VPN start right after an emergency stop")
            answerForegroundStartThenStop(startId)
            return
        }
        // The real notification needs the config, which is built behind the operation lock and a state load; the
        // system gives a few seconds only, so a plain one goes up at once.
        runCatching { promoteForeground(getString(R.string.app_name), connecting = true) }
            .onFailure { error -> AppLog.warn(LogTag, "Could not enter foreground for the Always-on start", error) }
        serviceScope.launch {
            var failed = false
            operationMutex.withLock {
                if (running) return@withLock
                runCatchingCancellable {
                    stateStore.awaitReady()
                    val resolvedState = stateStore.currentState
                        .resolveActiveNetworkConfig(applicationContext)
                        .withActiveTrafficConfigApplied()
                        .copy(runMode = RunModeVpnService)
                        .withResolvedDynamicLocalProxyPort()
                    val selectedServer = resolvedState.proxyServers
                        .firstOrNull { server -> server.id == resolvedState.selectedProxyServerId }
                        ?: error(getString(R.string.skipi_control_missing_server))
                    applicationContext.installProfileGeoFiles(resolvedState.activeTrafficConfig()?.resourceFileScope())
                    val config = VpnXrayConfigFactory.create(
                        context = applicationContext,
                        request = ProxyEngineStartRequest(
                            appState = resolvedState,
                            selectedServer = selectedServer,
                        ),
                    )
                    promoteVpnForeground(config, connecting = true)
                    startVpn(config)
                    stateStore.update { current ->
                        current.copy(
                            proxyRunning = true,
                            localProxyPort = resolvedState.localProxyPort,
                            unappliedRoutingRules = config.unappliedRules,
                        )
                    }
                    AppLog.info(LogTag, "Started system-managed Always-on VPN")
                }.onFailure { error ->
                    failed = true
                    AppLog.error(LogTag, "Failed to start system-managed Always-on VPN", error)
                    triggerHapticFeedback { vpnError() }
                    stopVpn(ForegroundNotificationDisposition.Remove)
                    stateStore.update { state -> state.copy(proxyRunning = false, unappliedRoutingRules = emptyList()) }
                }
            }
            if (failed) stopSelfOnMain(startId)
        }
    }

    override fun onDestroy() {
        invalidateCurrentOperation()
        serviceScope.launch {
            runCatchingCancellable {
                operationMutex.withLock {
                    val owner = tunnelOwner
                    if (owner != null && owner !== this@SkipiVpnService) {
                        // A newer instance already runs the tunnel; stopping the shared runtimes now would tear
                        // down its tunnel. Release only what this instance holds itself.
                        AppLog.info(LogTag, "Destroyed instance is not the tunnel owner; leaving the running tunnel alone")
                        runCatching { tunFileDescriptor?.close() }
                        tunFileDescriptor = null
                        connectionAccessLogJob?.cancel()
                        connectionAccessLogJob = null
                        unregisterNetworkHandoverCallback()
                        multilink?.releaseNetworks()
                        multilink = null
                        releaseWakeLock()
                    } else {
                        stopVpn(ForegroundNotificationDisposition.Remove)
                        if (owner === this@SkipiVpnService) tunnelOwner = null
                    }
                }
            }.onFailure { error ->
                AppLog.warn(LogTag, "Failed to stop VPN Service while destroying service", error)
            }
            serviceJob.cancel()
        }
        super.onDestroy()
    }

    override fun onRevoke() {
        invalidateCurrentOperation()
        running = false
        serviceScope.launch {
            runCatchingCancellable {
                operationMutex.withLock {
                    stopVpn(ForegroundNotificationDisposition.Remove)
                }
            }.onFailure { error ->
                AppLog.warn(LogTag, "Failed to clean up revoked VPN Service", error)
            }
            stateStore.update { state -> state.copy(proxyRunning = false) }
            ProxyTrafficStatsRuntimeStore.clear(applicationContext)
            ProxyTrafficStatsService.reconcile(applicationContext, null)
            stopSelfOnMain()
        }
        super.onRevoke()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (shouldForceFreeMemory(level, vpnRunning = running)) {
            forceFreeMemoryOffMain()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (running) forceFreeMemoryOffMain()
    }

    /** The Go GC behind forceFreeMemory() can pause for a while: never on the main thread, never twice at once. */
    private fun forceFreeMemoryOffMain() {
        if (!memoryFreeInProgress.compareAndSet(false, true)) return
        serviceScope.launch {
            try {
                SkipiCoreRuntime.forceFreeMemory()
            } finally {
                memoryFreeInProgress.set(false)
            }
        }
    }

    private fun stopSelfOnMain(startId: Int? = null) {
        val stop = {
            if (startId == null) stopSelf() else stopSelf(startId)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            stop()
        } else {
            mainHandler.post(stop)
        }
    }

    private suspend fun startVpn(config: VpnServiceStartConfig) = coroutineScope {
        AppLog.info(
            LogTag,
            "Starting VPN tunnel (session=${config.sessionName}, mtu=${config.mtu}, hevTun=${config.hevSocks5TunnelConfig != null}). Xray config: ${configFingerprint(config.xrayConfigJson)}",
        )
        if (decideVpnStart(nativeHealth) == VpnStartDecision.RefusedNativeRuntimeDirty) {
            // Never touch the native runtimes again in this process: they may still hold sockets or threads.
            showEmergencyRestartPrompt()
            throw IllegalStateException(getString(R.string.error_vpn_native_runtime_dirty))
        }
        val startedAt = android.os.SystemClock.elapsedRealtime()
        stopVpn(ForegroundNotificationDisposition.Keep)
        tunnelOwner = this@SkipiVpnService
        val stoppedAt = android.os.SystemClock.elapsedRealtime()
        currentConfig = config
        stateStore.update(persist = false) { state ->
            state.copy(unappliedRoutingRules = config.unappliedRules)
        }
        if (config.enableWakeLock) {
            acquireWakeLock()
        }
        config.coreLogPaths.clearCoreLogs(LogTag)
        // Start before Xray so startup and first DNS/access events cannot be
        // missed by a tailer that otherwise begins at the current file end.
        coreLogTailers = config.coreLogPaths.startCoreLogTailers()
        SkipiCoreRuntime.setSocketProtector { fd ->
            this@SkipiVpnService.protect(fd)
        }

        // Core starts hev on the TUN fd, so the TUN is established before the session starts.
        tunFileDescriptor = establishTun(config)
        val tunReadyAt = android.os.SystemClock.elapsedRealtime()
        val tunFd = tunFileDescriptor?.fd ?: error(getString(R.string.error_vpn_tun_fd_unavailable))
        SkipiCoreRuntime.start(
            context = this@SkipiVpnService,
            config = config,
            tunFd = tunFd,
        )
        val coreReadyAt = android.os.SystemClock.elapsedRealtime()
        LocalProxyRuntime.update(config.localProxyOptions)
        running = true
        promoteVpnForeground(config, connecting = false)
        ProxyQuickSettingsTileService.notifyVpnStateChanged(applicationContext, running = true)
        triggerHapticFeedback { vpnConnected() }
        AppLog.info(
            LogTag,
            "VPN start timing: stop=${stoppedAt - startedAt}ms, tun=${tunReadyAt - stoppedAt}ms, core=${coreReadyAt - tunReadyAt}ms, total=${android.os.SystemClock.elapsedRealtime() - startedAt}ms",
        )
        registerNetworkHandoverCallback(config)
        startConnectionAccessLog(config)
        startMultilink()
    }

    /** Link merging follows the saved settings for as long as this tunnel runs. */
    private fun startMultilink() {
        multilink?.stop()
        multilink = AndroidMultilink(
            context = applicationContext,
            scope = serviceScope,
            settings = stateStore.state.map { state -> state.multilink },
        ).also(AndroidMultilink::start)
    }

    /** Feeds the Access logs page from Core's connection log while the tunnel runs. */
    private fun startConnectionAccessLog(config: VpnServiceStartConfig) {
        connectionAccessLogJob?.cancel()
        connectionAccessLogJob = null
        if (!config.enableAccessLog) return
        val feed = ConnectionAccessLogFeed(
            repository = AndroidAccessLogRepository,
            read = SkipiCoreRuntime::readConnectionLog,
            formatTime = ::formatConnectionLogTime,
            labels = { config.outboundLabels },
        )
        connectionAccessLogJob = serviceScope.launch {
            while (isActive) {
                feed.poll()
                delay(connectionAccessLogPollMillis())
            }
        }
    }

    private fun establishTun(config: VpnServiceStartConfig): ParcelFileDescriptor {
        val builder = Builder()
            .setSession(config.sessionName)
            .setMtu(config.mtu)
            .addAddress(config.ipv4Address, config.ipv4PrefixLength)

        if (config.enableIpv6 && config.ipv6Address != null) {
            val prefixLength = if (config.ipv6PrefixLength > 0) config.ipv6PrefixLength else defaultIpv6TunAddress.prefixLength
            builder.addAddress(config.ipv6Address, prefixLength)
        }

        builder.applyVpnRoutes()

        if (config.enableLocalDns) {
            config.dnsServers.forEach { dnsServer ->
                builder.addDnsServer(dnsServer)
            }
            if (config.enableIpv6 && config.dnsServers.none { it.contains(":") }) {
                builder.addDnsServer(VpnDefaults.IPV6_DNS)
            }
        }

        builder.applyApplicationPolicy(config)
        builder.applyAppendHttpProxy(config)

        val pfd = builder.establish() ?: error(getString(R.string.error_vpn_tunnel_establish_failed))
        underlyingNetworkTracker.reset()
        if (config.enableSeamlessNetworkSwitching) {
            runCatching { setUnderlyingNetworks(null) }
        }
        return pfd
    }

    private fun Builder.applyVpnRoutes(): Builder {
        planVpnRoutes().forEach { route -> addRoute(route.address, route.prefixLength) }
        return this
    }

    private fun Builder.applyApplicationPolicy(config: VpnServiceStartConfig): Builder {
        val policy = config.applicationPolicy
        val selfPackageName = packageName
        when (policy.mode) {
            ProxyAppListModeWhitelist -> {
                val allowedCount = addAllowedApplications(policy.packageNames.filterNot { it.trim() == selfPackageName })
                if (allowedCount == 0) {
                    // An empty allowed list means "all apps" to Android, so use a full deny list instead.
                    addDisallowedApplications(installedPackageNames())
                }
            }

            ProxyAppListModeBlacklist -> {
                addDisallowedApplications(policy.packageNames + selfPackageName)
            }

            ProxyAppListModeGlobal -> {
                addDisallowedApplications(listOf(selfPackageName))
            }

            else -> Unit
        }
        AppLog.info(LogTag, "Excluded self package from VPN routing: $selfPackageName")
        return this
    }

    private fun Builder.applyAppendHttpProxy(config: VpnServiceStartConfig): Builder {
        if (config.appendHttpProxyOptions.enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setHttpProxy(ProxyInfo.buildDirectProxy(LocalProxyLoopbackAddress, config.appendHttpProxyOptions.port))
            AppLog.info(
                LogTag,
                "Appended VPN HTTP proxy: $LocalProxyLoopbackAddress:${config.appendHttpProxyOptions.port}",
            )
        }
        return this
    }

    private fun Builder.addAllowedApplications(packageNames: List<String>): Int {
        return packageNames.toTrimmedNonEmptyDistinctList().count { packageName ->
            addApplicationIfInstalled(packageName) {
                addAllowedApplication(packageName)
            }
        }
    }

    private fun Builder.addDisallowedApplications(packageNames: List<String>): Int {
        return packageNames.toTrimmedNonEmptyDistinctList().count { packageName ->
            addApplicationIfInstalled(packageName) {
                addDisallowedApplication(packageName)
            }
        }
    }

    private fun addApplicationIfInstalled(packageName: String, addApplication: () -> Unit): Boolean {
        return runCatching {
            addApplication()
        }.fold(
            onSuccess = { true },
            onFailure = { error ->
                if (error is PackageManager.NameNotFoundException) {
                    false
                } else {
                    throw error
                }
            },
        )
    }

    private fun installedPackageNames(): List<String> {
        return packageManager.getInstalledApplicationsCompat()
            .map { applicationInfo -> applicationInfo.packageName }
            .distinct()
    }

    private fun stopVpn(
        notificationDisposition: ForegroundNotificationDisposition = ForegroundNotificationDisposition.Remove,
    ) {
        stopWatchdog.guard { stopVpnBounded(notificationDisposition) }
        // The bounded stop returns even when a native step stayed stuck; tell the user now
        // instead of letting the next connect be the first sign that the app must restart.
        if (nativeHealth.isDirty) showEmergencyRestartPrompt()
    }

    /**
     * Native stops are bounded; Core stops hev, Xray and AmneziaWG itself, then the log tailers, and only
     * then the TUN fd. [finalStop] is false for a network handover, where the
     * tailers and the socket protector must survive the restart.
     */
    private fun stopNativeRuntimes(reason: String, finalStop: Boolean) {
        if (nativeHealth.isDirty) {
            // An earlier stop is still stuck in native code; calling into it again would just hang again.
            AppLog.warn(LogTag, "Skipping native stops ($reason): the native runtime is already dirty")
        } else {
            val coreOutcome = boundedSteps.run("core", NativeStopStepDeadlineMillis) {
                SkipiCoreRuntime.stop()
                // The native side keeps the protector in a process-wide singleton; drop the reference to this service.
                if (finalStop) SkipiCoreRuntime.clearSocketProtector()
            }
            // Core detaches a hung close and returns in time, but the leaked instance still holds sockets.
            if (coreOutcome == StepOutcome.Completed) markDirtyIfCoreAbandoned()
        }
        if (finalStop) {
            val tailers = coreLogTailers
            boundedSteps.run("tailers", NativeStopStepDeadlineMillis) { tailers.stopCoreLogTailers() }
            coreLogTailers = emptyList()
        }
    }

    private fun markDirtyIfCoreAbandoned() {
        SkipiCoreRuntime.abandonedInstancesDirtyReason()?.let { nativeHealth.markDirty(it) }
    }

    private fun stopVpnBounded(notificationDisposition: ForegroundNotificationDisposition) {
        multilink?.stop()
        multilink = null
        unregisterNetworkHandoverCallback()
        NetworkHandoverRecoveryGate.clear()
        releaseWakeLock()
        connectionAccessLogJob?.cancel()
        connectionAccessLogJob = null
        currentConfig = null
        stopNativeRuntimes("stopping VPN Service", finalStop = true)
        // On a timeout the TUN is closed anyway: the emergency stop kills the process next.
        runCatching {
            tunFileDescriptor?.close()
        }.onFailure { error ->
            AppLog.warn(LogTag, "Failed to close VPN TUN file descriptor", error)
        }
        tunFileDescriptor = null
        LocalProxyRuntime.clear()
        running = false
        stateStore.update(persist = false) { state ->
            state.copy(unappliedRoutingRules = emptyList())
        }
        applyForegroundNotificationDisposition(notificationDisposition)
        if (notificationDisposition != ForegroundNotificationDisposition.Keep) {
            ProxyQuickSettingsTileService.notifyVpnStateChanged(applicationContext, running = false)
            triggerHapticFeedback { vpnDisconnected() }
        }
    }

    /**
     * Last resort for a hung stop. It must not take [operationMutex] (the hung
     * operation holds it) nor run on [serviceScope], so it uses its own thread.
     * Explicit user action: the tunnel is torn down and traffic is no longer
     * protected unless system Always-on VPN with "Block connections without
     * VPN" is on; the in-app kill switch (HoldBlackhole) cannot survive it.
     */
    private fun handleEmergencyStop() {
        AppLog.warn(LogTag, "Emergency stop requested")
        EmergencyStopCoordinator(
            health = nativeHealth,
            steps = boundedSteps,
            actions = EmergencyActions(),
            killer = AndroidProcessKiller,
        ).runOnDedicatedThread()
    }

    private inner class EmergencyActions : EmergencyStopActions {
        override fun markStoppedAndPersistIntent() {
            invalidateCurrentOperation()
            running = false
            // proxyRunning is not persisted; the marker is what stops auto-connect on the next app open
            // and a sticky or Always-on restart from bringing the tunnel straight back.
            runCatching { emergencyMarker.record() }
            runCatching {
                stateStore.update(persist = false) { state ->
                    state.copy(proxyRunning = false, unappliedRoutingRules = emptyList())
                }
            }
            runCatching { unregisterNetworkHandoverCallback() }
            NetworkHandoverRecoveryGate.clear()
            releaseMultilinkNetworks()
            runCatching { releaseWakeLock() }
            connectionAccessLogJob?.cancel()
            connectionAccessLogJob = null
            currentConfig = null
            runCatching { notificationManager.cancel(EmergencyPromptNotificationId) }
        }

        /** Core is stopped by the next step, so only the networks are given back; bounded, as Core takes the links. */
        private fun releaseMultilinkNetworks() {
            val merging = multilink ?: return
            multilink = null
            boundedSteps.run("multilink", EmergencyStopStepDeadlineMillis) { merging.releaseNetworks() }
        }

        override fun stopCore() {
            SkipiCoreRuntime.forceStopCore()
            SkipiCoreRuntime.clearSocketProtector()
            markDirtyIfCoreAbandoned()
        }

        override fun stopTailers() {
            val tailers = coreLogTailers
            coreLogTailers = emptyList()
            tailers.stopCoreLogTailers()
        }

        override fun closeTun() {
            tunFileDescriptor?.close()
            tunFileDescriptor = null
            LocalProxyRuntime.clear()
        }

        override fun stopService() {
            applyForegroundNotificationDisposition(ForegroundNotificationDisposition.Remove)
            runCatching { notificationManager.cancel(VpnForegroundNotification.NotificationId) }
            runCatching {
                ProxyTrafficStatsRuntimeStore.clear(applicationContext)
                ProxyTrafficStatsService.reconcile(applicationContext, null)
            }
            stopSelfOnMain()
        }

        override fun notifyStateChanged() {
            ProxyQuickSettingsTileService.notifyVpnStateChanged(applicationContext, running = false)
            runCatching {
                kotlinx.coroutines.runBlocking {
                    kotlinx.coroutines.withTimeoutOrNull(1_000) {
                        features.widgets.SkipiWidgetRenderer.renderAll(applicationContext)
                    }
                }
            }
        }

        override fun prepareRelaunch() {
            SkipiCoreRuntime.forceStopAbandonedCoreInstances()
            EmergencyRelaunch.schedule(applicationContext, notificationManager, contentIntent)
        }
    }

    private fun emergencyStopPendingIntent(): PendingIntent = PendingIntent.getService(
        this,
        0,
        SkipiVpnServiceIntents.emergencyStopIntent(this),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Posted over the VPN notification only while a normal stop is hung. */
    private fun showStopStuckNotification() {
        VpnForegroundNotification.ensureChannel(this, notificationManager)
        notificationManager.notify(
            VpnForegroundNotification.NotificationId,
            VpnForegroundNotification.newBuilder(this)
                .setSmallIcon(R.drawable.ic_qs_proxy)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.vpn_stop_stuck_text))
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setLocalOnly(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(
                    Notification.Action.Builder(null, getString(R.string.vpn_emergency_stop_action), emergencyStopPendingIntent())
                        .build(),
                )
                .build(),
        )
    }

    /** Shown when a start is refused because a native runtime is stuck, so the user can restart the app. */
    private fun showEmergencyRestartPrompt() {
        runCatching {
            VpnForegroundNotification.ensureChannel(this, notificationManager)
            notificationManager.notify(
                EmergencyPromptNotificationId,
                VpnForegroundNotification.newBuilder(this)
                    .setSmallIcon(R.drawable.ic_qs_proxy)
                    .setContentTitle(getString(R.string.app_name))
                    .setContentText(getString(R.string.error_vpn_native_runtime_dirty))
                    .setStyle(Notification.BigTextStyle().bigText(getString(R.string.error_vpn_native_runtime_dirty)))
                    .setContentIntent(contentIntent)
                    .setAutoCancel(true)
                    .addAction(
                        Notification.Action.Builder(null, getString(R.string.vpn_emergency_stop_action), emergencyStopPendingIntent())
                            .build(),
                    )
                    .build(),
            )
        }
    }

    private fun triggerHapticFeedback(action: AppHapticFeedback.() -> Unit) {
        runCatching {
            val haptics = AppHapticFeedback(applicationContext) {
                stateStore.currentState.enableHaptics
            }
            haptics.action()
        }
    }

    private fun promoteVpnForeground(
        config: VpnServiceStartConfig,
        connecting: Boolean,
    ) = promoteForeground(config.sessionName.ifBlank { getString(R.string.app_name) }, connecting)

    /**
     * Every startForegroundService() call must be answered with startForeground() within seconds, even when the
     * request is then dropped (config gone, a newer operation took over): an unanswered one crashes the app with
     * ForegroundServiceDidNotStartInTimeException. This answers with the plain notification and stops again.
     */
    private fun answerForegroundStartThenStop(startId: Int) {
        val alreadyForeground = ownsForegroundNotification
        runCatching { promoteForeground(getString(R.string.app_name), connecting = true) }
            .onFailure { error -> AppLog.warn(LogTag, "Could not answer the foreground start request", error) }
        if (!alreadyForeground && !running) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            ownsForegroundNotification = false
        }
        stopSelfOnMain(startId)
    }

    private fun promoteForeground(
        title: String,
        connecting: Boolean,
    ) {
        VpnForegroundNotification.ensureChannel(this, notificationManager)
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, VpnForegroundNotification.ChannelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
            .setSmallIcon(R.drawable.ic_qs_proxy)
            .setContentTitle(title)
            .setContentText(
                getString(
                    if (connecting) R.string.quick_settings_tile_processing else R.string.quick_settings_tile_running,
                ),
            )
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setLocalOnly(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                VpnForegroundNotification.NotificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(VpnForegroundNotification.NotificationId, notification)
        }
        ownsForegroundNotification = true
    }

    private fun applyForegroundNotificationDisposition(
        notificationDisposition: ForegroundNotificationDisposition,
    ) {
        if (!ownsForegroundNotification || notificationDisposition == ForegroundNotificationDisposition.Keep) return
        stopForeground(
            when (notificationDisposition) {
                ForegroundNotificationDisposition.Detach -> STOP_FOREGROUND_DETACH
                ForegroundNotificationDisposition.Remove -> STOP_FOREGROUND_REMOVE
                ForegroundNotificationDisposition.Keep -> error("Keep is handled above")
            },
        )
        ownsForegroundNotification = false
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "skipi:vpn_tunnel")?.apply {
                setReferenceCounted(false)
                acquire()
            }
            AppLog.info(LogTag, "Acquired partial WakeLock for VPN tunnel")
        }.onFailure { error ->
            AppLog.warn(LogTag, "Failed to acquire partial WakeLock", error)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
        }.onFailure { error ->
            AppLog.warn(LogTag, "Failed to release partial WakeLock", error)
        }
        wakeLock = null
    }

    /**
     * Watches the actual physical upstream independently of optional profile
     * automation. Existing outbound sockets can stay bound to a disappeared
     * Wi-Fi/LTE link, so a real handover requires a small in-place runtime
     * restart instead of making the user reconnect the whole VPN manually.
     */
    private fun registerNetworkHandoverCallback(config: VpnServiceStartConfig) {
        if (!config.enableSeamlessNetworkSwitching || networkHandoverCallback != null) return
        val connectivityManager = getSystemService(ConnectivityManager::class.java) ?: return
        val initialNetwork = connectivityManager.activePhysicalNetwork()
        physicalNetworkHandoverTracker.reset(
            initialNetwork,
            connectivityManager.linkFingerprint(initialNetwork),
            connectivityManager.isValidated(initialNetwork),
        )
        handoverRecoveryFailures = 0
        handoverRetryNotBefore = 0L

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scheduleNetworkHandoverReconciliation(this)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                if (
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) &&
                    !networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                ) {
                    scheduleNetworkHandoverReconciliation(this)
                }
            }

            // A cell change or reattach keeps the same Network but moves it to another interface or address.
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                scheduleNetworkHandoverReconciliation(this)
            }

            override fun onLost(network: Network) {
                scheduleNetworkHandoverReconciliation(this)
            }
        }
        networkHandoverCallback = callback
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            connectivityManager.registerNetworkCallback(request, callback)
            updateUnderlyingNetworks(initialNetwork)
            AppLog.info(LogTag, "Registered physical-network handover observer (initial=$initialNetwork)")
        }.onFailure { error ->
            if (networkHandoverCallback === callback) {
                networkHandoverCallback = null
            }
            physicalNetworkHandoverTracker.clear()
            AppLog.warn(LogTag, "Failed to observe physical network handovers", error)
        }
    }

    private fun unregisterNetworkHandoverCallback() {
        val callback = networkHandoverCallback
        networkHandoverCallback = null
        cancelPendingNetworkHandover()
        physicalNetworkHandoverTracker.clear()
        if (callback == null) return
        runCatching {
            getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback)
        }.onFailure { error ->
            AppLog.warn(LogTag, "Failed to stop physical-network handover observer", error)
        }
    }

    /**
     * Callbacks arrive in bursts during Wi-Fi/LTE handover. Only the delayed
     * task is cancellable: once recovery starts it remains serialized with a
     * user start/stop request through [operationMutex].
     */
    private fun scheduleNetworkHandoverReconciliation(
        callback: ConnectivityManager.NetworkCallback,
        delayMillis: Long = networkHandoverDebounceMillis(),
    ) {
        if (networkHandoverCallback !== callback) return
        val token = Any()
        synchronized(networkHandoverLock) {
            if (networkHandoverCallback !== callback) return
            pendingNetworkHandover?.job?.cancel()
            val job = serviceScope.launch {
                delay(delayMillis)
                val shouldReconcile = synchronized(networkHandoverLock) {
                    if (pendingNetworkHandover?.token !== token) {
                        false
                    } else {
                        pendingNetworkHandover = null
                        true
                    }
                }
                if (shouldReconcile) {
                    reconcileNetworkHandover(callback)
                }
            }
            pendingNetworkHandover = PendingNetworkHandover(token, job)
        }
    }

    private fun cancelPendingNetworkHandover() {
        synchronized(networkHandoverLock) {
            pendingNetworkHandover?.job?.cancel()
            pendingNetworkHandover = null
        }
    }

    private suspend fun reconcileNetworkHandover(callback: ConnectivityManager.NetworkCallback) {
        if (networkHandoverCallback !== callback) return
        val connectivityManager = getSystemService(ConnectivityManager::class.java) ?: return

        operationMutex.withLock {
            if (networkHandoverCallback !== callback) return@withLock
            val config = currentConfig ?: return@withLock
            if (!running || !config.enableSeamlessNetworkSwitching) return@withLock

            // This delayed worker is outside NetworkCallback. Taking the
            // snapshot under the operation lock avoids recovering an upstream
            // that a concurrent full VPN restart has already replaced.
            val currentNetwork = connectivityManager.activePhysicalNetwork()
            val changed = physicalNetworkHandoverTracker.observe(
                currentNetwork,
                connectivityManager.linkFingerprint(currentNetwork),
                connectivityManager.isValidated(currentNetwork),
            )
            if (changed) {
                // A new path: whatever failed on the previous one starts over without waiting.
                handoverRecoveryFailures = 0
                handoverRetryNotBefore = 0L
            }
            updateUnderlyingNetworks(currentNetwork)
            if (currentNetwork == null || !physicalNetworkHandoverTracker.hasPendingRecovery(currentNetwork)) {
                return@withLock
            }
            // After a failed recovery the retry keeps its pause: on cellular, signal-strength callbacks come every
            // few seconds and would otherwise restart the core over and over.
            val waitMillis = handoverRetryNotBefore - android.os.SystemClock.elapsedRealtime()
            if (waitMillis > 0) {
                scheduleNetworkHandoverReconciliation(callback, waitMillis)
                return@withLock
            }

            // A network rule can deliberately restart or disconnect the VPN.
            // Let that full operation own this handover instead of rebuilding
            // TUN/core immediately before it. The operation-owned gate is
            // released in the caller's finally block on success or failure.
            if (NetworkHandoverRecoveryGate.isNetworkAutomationHandoverPending()) {
                scheduleNetworkHandoverReconciliation(callback, ExternalVpnOperationRetryMillis)
                return@withLock
            }

            physicalNetworkHandoverTracker.acknowledgeRecovery(currentNetwork)
            reloadRuntimeAfterNetworkHandover(config, currentNetwork, callback)
        }
    }

    private fun networkHandoverDebounceMillis(): Long {
        val state = stateStore.state.value
        val hasEnabledRules = state.networkAutomationRules.any { rule -> rule.enabled }
        return if ((state.enableNetworkAutomation || state.enableOnDemandVpn) && hasEnabledRules) {
            // NetworkAutomationMonitor first coalesces callback bursts. Give it
            // priority to reserve a full server switch/disconnect when needed.
            NetworkHandoverWithAutomationDebounceMillis
        } else {
            NetworkHandoverDebounceMillis
        }
    }

    private fun updateUnderlyingNetworks(network: Network?) {
        runCatching {
            underlyingNetworkTracker.update(network) { changed ->
                setUnderlyingNetworks(changed?.let { arrayOf(it) }).also { updated ->
                    if (!updated) {
                        AppLog.warn(LogTag, "Could not update VPN underlying network: tunnel is no longer established")
                    }
                }
            }
        }.onFailure { error ->
            AppLog.warn(LogTag, "Failed to update VPN underlying network", error)
        }
    }

    private suspend fun reloadRuntimeAfterNetworkHandover(
        config: VpnServiceStartConfig,
        network: Network,
        callback: ConnectivityManager.NetworkCallback,
    ) {
        AppLog.info(LogTag, "Physical network changed to $network; recreating TUN and proxy runtime")
        runCatchingCancellable {
            stopNativeRuntimes("network handover", finalStop = false)
            // A stuck native runtime must not be restarted over; fail the recovery (kill switch semantics apply).
            check(decideVpnStart(nativeHealth) == VpnStartDecision.Allowed) {
                getString(R.string.error_vpn_native_runtime_dirty)
            }
            // The old TUN stays open until its replacement is established, so
            // packets are blackholed instead of leaking through the physical
            // network while the core restarts.
            val previousTun = tunFileDescriptor
            val newTun = establishTun(config)
            tunFileDescriptor = newTun
            runCatching { previousTun?.close() }
                .onFailure { error -> AppLog.warn(LogTag, "Failed to close previous TUN after network handover", error) }
            updateUnderlyingNetworks(network)
            SkipiCoreRuntime.setSocketProtector { fd ->
                this@SkipiVpnService.protect(fd)
            }
            SkipiCoreRuntime.start(
                context = this@SkipiVpnService,
                config = config,
                tunFd = newTun.fd,
            )
        }.onSuccess {
            handoverRecoveryFailures = 0
            handoverRetryNotBefore = 0L
            AppLog.info(LogTag, "Recovered VPN runtime after physical network handover")
        }.onFailure { error ->
            AppLog.error(LogTag, "Failed to recover VPN runtime after physical network handover", error)
            if (handoverRecoveryFailureAction(config.enableKillSwitch) == HandoverRecoveryFailureAction.HoldBlackhole) {
                // The TUN is still established with no core behind it, so traffic is dropped, not leaked. The
                // recovery is tried again on this same network: before, only another network change retried it,
                // and the phone stayed offline until airplane mode made one.
                val delayMillis = handoverRetryDelayMillis(handoverRecoveryFailures++)
                handoverRetryNotBefore = android.os.SystemClock.elapsedRealtime() + delayMillis
                physicalNetworkHandoverTracker.retryRecovery(network)
                scheduleNetworkHandoverReconciliation(callback, delayMillis)
                AppLog.warn(LogTag, "Kill switch: keeping the TUN up without a core; retrying the recovery in ${delayMillis}ms")
                return@onFailure
            }
            stopVpn(ForegroundNotificationDisposition.Remove)
            stateStore.update { state -> state.copy(proxyRunning = false) }
            ProxyTrafficStatsRuntimeStore.clear(applicationContext)
            ProxyTrafficStatsService.reconcile(applicationContext, null)
            stopSelfOnMain()
        }
    }

    private data class PendingNetworkHandover(
        val token: Any,
        val job: Job,
    )

    private enum class ForegroundNotificationDisposition {
        /** A replacement configuration is about to take ownership immediately. */
        Keep,
        /** The paused traffic notification has already become the foreground owner. */
        Detach,
        /** The tunnel is fully disconnected. */
        Remove,
    }

    companion object {
        private const val LogTag = "SkipiVpnService"
        private const val RequestQueueLogThresholdMillis = 100L
        private const val NetworkHandoverDebounceMillis = 750L
        private const val NetworkHandoverWithAutomationDebounceMillis = 1_500L
        private const val ExternalVpnOperationRetryMillis = 500L
        private const val EmergencyPromptNotificationId = 3002

        private val mutableRunning = MutableStateFlow(false)
        internal val runningState: StateFlow<Boolean> = mutableRunning.asStateFlow()
        private var running: Boolean
            get() = mutableRunning.value
            set(value) {
                mutableRunning.value = value
            }

        /**
         * Shared by every service instance: the native runtimes, the socket protector and [running] are process-wide,
         * so an instance Android is still destroying must not interleave with the one that replaced it.
         */
        private val operationMutex = Mutex()

        /** The instance whose start produced the tunnel that is up; a destroyed older instance must not stop it. */
        @Volatile
        private var tunnelOwner: SkipiVpnService? = null

        private val memoryFreeInProgress = AtomicBoolean(false)

        private val startMutex = Mutex()
        private val stopRequestLock = Any()
        private val operationSequence = AtomicLong()
        private val latestOperationId = AtomicLong()

        @Volatile
        private var pendingStart: PendingStart? = null

        internal suspend fun start(context: Context, config: VpnServiceStartConfig) {
            val queuedAt = SystemClock.elapsedRealtime()
            startMutex.withLock {
                val lockWaitMillis = SystemClock.elapsedRealtime() - queuedAt
                if (lockWaitMillis >= RequestQueueLogThresholdMillis) {
                    AppLog.info(LogTag, "VPN start waited ${lockWaitMillis}ms for a service request")
                }
                val request = PendingStart(
                    operationId = nextOperationId(),
                    result = CompletableDeferred(),
                )
                pendingStart = request
                try {
                    ContextCompat.startForegroundService(
                        context.applicationContext,
                        SkipiVpnServiceIntents.startIntent(
                            context = context.applicationContext,
                            config = config,
                            operationId = request.operationId,
                        ),
                    )
                    withTimeout(15_000.milliseconds) {
                        request.result.await()
                    }.getOrThrow()
                } catch (error: TimeoutCancellationException) {
                    invalidateOperation(request.operationId)
                    VpnServiceStartConfigStore.remove(request.operationId)
                    throw IllegalStateException("VPN service start timed out", error)
                } catch (error: Throwable) {
                    invalidateOperation(request.operationId)
                    VpnServiceStartConfigStore.remove(request.operationId)
                    throw error
                } finally {
                    if (pendingStart === request) {
                        pendingStart = null
                    }
                }
            }
        }

        @Volatile
        private var pendingStop: PendingStop? = null

        internal suspend fun stop(
            context: Context,
            keepForegroundNotification: Boolean = false,
        ) {
            val request = startMutex.withLock {
                requestStop(context, keepForegroundNotification)
            }
            awaitStop(request)
        }

        /**
         * Sends STOP immediately, even while a previous START is waiting for
         * its bounded service callback. The newer operation id invalidates the
         * stale start so it cannot own a tunnel after recovery was requested.
         */
        internal suspend fun forceStop(context: Context) {
            awaitStop(requestStop(context, keepForegroundNotification = false))
        }

        private fun requestStop(
            context: Context,
            keepForegroundNotification: Boolean,
        ): PendingStop = synchronized(stopRequestLock) {
            pendingStop ?: PendingStop(
                operationId = nextOperationId(),
                result = CompletableDeferred(),
            ).also { pending ->
                pendingStop = pending
                running = false
                runCatching {
                    context.applicationContext.startService(
                        SkipiVpnServiceIntents.stopIntent(
                            context = context.applicationContext,
                            operationId = pending.operationId,
                            keepForegroundNotification = keepForegroundNotification,
                        ),
                    )
                }.onFailure { error ->
                    AppLog.warn(LogTag, "Failed to request VPN service stop", error)
                    pending.result.complete(Unit)
                }
            }
        }

        private suspend fun awaitStop(request: PendingStop) {
            try {
                withTimeout(5_000.milliseconds) {
                    request.result.await()
                }
            } catch (error: TimeoutCancellationException) {
                // Keep this operation current. A delayed STOP must still
                // tear down the old core unless a newer START supersedes it.
                AppLog.warn(LogTag, "VPN service stop timed out", error)
            } finally {
                clearPendingStop(request)
            }
        }

        internal fun isRunning(): Boolean {
            return running && SkipiCoreRuntime.isRunning()
        }

        private fun nextOperationId(): Long {
            return operationSequence.incrementAndGet().also(latestOperationId::set)
        }

        private fun invalidateOperation(operationId: Long) {
            val invalidationId = operationSequence.incrementAndGet()
            latestOperationId.compareAndSet(operationId, invalidationId)
        }

        private fun invalidateCurrentOperation() {
            latestOperationId.set(operationSequence.incrementAndGet())
        }

        private fun isLatestOperation(operationId: Long): Boolean {
            return latestOperationId.get() == operationId
        }

        private fun completeStart(operationId: Long, result: Result<Unit>) {
            val request = pendingStart
            if (request != null && request.operationId == operationId) {
                request.result.complete(result)
                pendingStart = null
            }
        }

        private fun completeStop(operationId: Long) {
            synchronized(stopRequestLock) {
                val request = pendingStop
                if (request != null && request.operationId == operationId) {
                    request.result.complete(Unit)
                    pendingStop = null
                }
            }
        }

        private fun clearPendingStop(request: PendingStop) {
            synchronized(stopRequestLock) {
                if (pendingStop === request) {
                    pendingStop = null
                }
            }
        }

        private data class PendingStart(
            val operationId: Long,
            val result: CompletableDeferred<Result<Unit>>,
        )

        private data class PendingStop(
            val operationId: Long,
            val result: CompletableDeferred<Unit>,
        )
    }
}

/** A system-started Always-on service has no private SKIPI operation marker. */
internal fun isSystemManagedVpnStart(action: String?): Boolean {
    return action != SkipiVpnServiceIntents.ACTION_START &&
        action != SkipiVpnServiceIntents.ACTION_STOP &&
        action != SkipiVpnServiceIntents.ACTION_EMERGENCY_STOP
}

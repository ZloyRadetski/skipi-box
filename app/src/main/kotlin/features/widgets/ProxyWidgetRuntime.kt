// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.widgets

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import data.AndroidAppStateStore
import engine.stats.CoreTrafficStatsSampler
import engine.stats.ProxyTrafficStatsRuntime
import engine.stats.XrayTrafficBytes
import engine.stats.trafficStatsNotificationRefreshIntervalMillis
import features.logs.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import platform.CoreTrafficBytes
import utils.runCatchingCancellable

/**
 * Keeps home screen widgets in sync while the app process is alive:
 * re-renders them on relevant state changes and polls live traffic speeds
 * from the process-wide SkipiCore sampler whenever the tunnel is running.
 *
 * Battery care: this is a consumer, not another reader. It holds a passive sampler lease only while a widget
 * is placed, and writes nothing while the screen is off (launcher stays asleep).
 */
internal class ProxyWidgetRuntime(
    private val context: Context,
    private val scope: CoroutineScope,
    private val hasPlacedWidgets: (() -> Boolean)? = null,
    private val renderWidgets: suspend () -> Unit = { SkipiWidgetRenderer.renderAll(context) },
    private val pushTraffic: (WidgetSpeedSample) -> Unit = { SkipiWidgetRenderer.updateTraffic(context, it) },
) {
    private val stateStore by lazy { AndroidAppStateStore.get(context) }
    private val speedWriteGate = WidgetSpeedWriteGate()
    private val powerManager by lazy { context.getSystemService(PowerManager::class.java) }
    private var pollingJob: Job? = null
    private val widgetsRevision = MutableStateFlow(0)

    /** Set when the screen turns on: the next sample is written even if nothing moved since the last one. */
    @Volatile
    private var freshSampleDue = false

    @Volatile
    private var isScreenInteractive = true

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    freshSampleDue = true
                    CoreTrafficStatsSampler.onScreenTurnedOn()
                    scope.launch(Dispatchers.IO) {
                        if (hasWidgets()) {
                            runCatchingCancellable { renderWidgets() }
                                .onFailure { error ->
                                    AppLog.warn(LogTag, "Failed to refresh widgets after screen-on", error)
                                }
                        }
                    }
                }
                Intent.ACTION_SCREEN_OFF -> isScreenInteractive = false
            }
        }
    }

    fun start() {
        isScreenInteractive = powerManager?.isInteractive ?: true
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            ContextCompat.registerReceiver(
                context,
                screenStateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        scope.launch {
            var renderedKey: WidgetStateKey? = null
            stateStore.state
                .map { state ->
                    WidgetStateKey(
                        running = state.proxyRunning,
                        selectedProxyServerId = state.selectedProxyServerId,
                        activeTrafficConfigId = state.activeTrafficConfigId,
                        runMode = state.runMode,
                    )
                }
                .distinctUntilChanged()
                .combine(widgetsRevision) { key, _ -> key }
                .collect { key ->
                    val poll = key.running && hasWidgets()
                    if (!poll) {
                        pollingJob?.cancel()
                        pollingJob = null
                        if (!key.running) {
                            WidgetSpeedStore.clear(context)
                            speedWriteGate.reset()
                        }
                    }
                    // A newly placed widget is rendered by its provider.
                    if (key != renderedKey) {
                        renderedKey = key
                        runCatchingCancellable { renderWidgets() }.onFailure { error ->
                            AppLog.warn(LogTag, "Failed to render SKIPI home screen widgets", error)
                        }
                    }
                    if (poll) startPolling()
                }
        }
    }

    private fun startPolling() {
        if (pollingJob?.isActive == true) return
        pollingJob =
            scope.launch(Dispatchers.IO) {
                CoreTrafficStatsSampler.acquire(context, passiveIntervalMillis = userIntervalMillis()).use { lease ->
                    launch {
                        stateStore.state
                            .map { userIntervalMillis() }
                            .distinctUntilChanged()
                            .collect { lease.updatePassiveIntervalMillis(it) }
                    }
                    var previousRuntime: ProxyTrafficStatsRuntime? = null
                    var previousTotals = emptyMap<String, CoreTrafficBytes>()
                    var previousAtElapsedRealtime = 0L
                    var sessionTotals = XrayTrafficBytes()
                    CoreTrafficStatsSampler.samples.collect { sharedSample ->
                        if (sharedSample != null) {
                            val runtime = sharedSample.runtime
                            val totals = sharedSample.snapshot.outbound
                            if (runtime != previousRuntime) {
                                previousRuntime = runtime
                                previousTotals = emptyMap()
                                previousAtElapsedRealtime = 0L
                                sessionTotals = XrayTrafficBytes()
                            }
                            val now = sharedSample.sampledAtElapsedRealtime
                            if (previousAtElapsedRealtime > 0L && totals.isNotEmpty()) {
                                var uplinkDelta = 0L
                                var downlinkDelta = 0L
                                totals.forEach { (tag, bytes) ->
                                    val before = previousTotals[tag] ?: CoreTrafficBytes()
                                    uplinkDelta += (bytes.uplink - before.uplink).coerceAtLeast(0L)
                                    downlinkDelta += (bytes.downlink - before.downlink).coerceAtLeast(0L)
                                }
                                sessionTotals += XrayTrafficBytes(uplink = uplinkDelta, downlink = downlinkDelta)
                                val elapsedSeconds =
                                    ((now - previousAtElapsedRealtime).coerceAtLeast(1L)).toDouble() / 1000.0
                                val sample =
                                    WidgetSpeedSample(
                                        uplinkBytesPerSecond = (uplinkDelta / elapsedSeconds).toLong(),
                                        downlinkBytesPerSecond = (downlinkDelta / elapsedSeconds).toLong(),
                                        totalUplinkBytes = sessionTotals.uplink,
                                    totalDownlinkBytes = sessionTotals.downlink,
                                    updatedAtElapsedRealtime = now,
                                )
                                // Nobody sees the widgets with the screen off.
                                val moved = uplinkDelta + downlinkDelta > 0L
                                if (isScreenInteractive && (moved || freshSampleDue) && hasWidgets()) {
                                    if (freshSampleDue) {
                                        freshSampleDue = false
                                        speedWriteGate.reset()
                                    }
                                    if (speedWriteGate.shouldWrite(now)) {
                                        WidgetSpeedStore.write(context, sample)
                                    }
                                    runCatching { pushTraffic(sample) }
                                        .onFailure { error ->
                                            AppLog.warn(LogTag, "Failed to update widget traffic", error)
                                        }
                                }
                            }
                            previousTotals = totals
                            previousAtElapsedRealtime = now
                        } else {
                            // Tunnel stopped: reset the baseline until it starts again.
                            previousRuntime = null
                            previousTotals = emptyMap()
                            previousAtElapsedRealtime = 0L
                            sessionTotals = XrayTrafficBytes()
                        }
                    }
                }
            }
    }

    /** A widget was placed or removed. */
    fun onWidgetsChanged() {
        widgetsRevision.update { it + 1 }
    }

    private fun userIntervalMillis(): Long = trafficStatsNotificationRefreshIntervalMillis(
        stateStore.state.value.trafficStatsNotificationRefreshIntervalSeconds,
    )

    private fun hasWidgets(): Boolean {
        hasPlacedWidgets?.let { return it() }
        val manager = AppWidgetManager.getInstance(context) ?: return false
        return listOf(
            SkipiWidgetProvider::class.java,
            SkipiControlWidgetProvider::class.java,
        ).any { providerClass ->
            manager.getAppWidgetIds(ComponentName(context, providerClass)).isNotEmpty()
        }
    }

    private data class WidgetStateKey(
        val running: Boolean,
        val selectedProxyServerId: Int,
        val activeTrafficConfigId: Int,
        val runMode: Int,
    )

    private companion object {
        private const val LogTag = "ProxyWidgetRuntime"
    }
}

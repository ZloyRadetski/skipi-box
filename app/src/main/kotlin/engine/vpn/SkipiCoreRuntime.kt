// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

import android.content.Context
import app.R
import engine.hevtun.ensureLogDirectory
import engine.hevtun.toConfigYaml
import features.logs.AppLog
import features.logs.CoreLogTailerPollingPolicy
import features.resources.geo.prepareGeoFilesForCore
import features.resources.runtime.geoLibrary
import engine.xray.initializeAndroidXrayCoreEnvironment
import engine.xray.xrayConfigWithoutRefusedMember
import app.skipi.core.skipicore.CoreCallbackHandler
import app.skipi.core.skipicore.CoreController
import app.skipi.core.skipicore.Skipicore
import app.skipi.core.skipicore.SocketProtector
import app.skipi.core.skipicore.StateListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreTrafficSnapshot
import platform.parseCoreTrafficSnapshot
import java.io.File

// Used by the standalone AmneziaWG latency probe; the VPN start path waits inside Core.
internal const val NativeBridgeReadinessTimeoutMillis = 8_000L
private const val NativeBridgeReadinessPollIntervalMillis = 200L
private const val NativeBridgeSocksConnectTimeoutMillis = 300

internal object SkipiCoreRuntime {
    @Volatile
    private var coreController: CoreController? = null
    @Volatile
    var activeAmneziaWgBridge: ActiveAmneziaWgBridge? = null
        private set
    @Volatile
    private var amneziaWgSocketProtectorConfigured = false

    suspend fun start(
        context: Context,
        config: VpnServiceStartConfig,
        tunFd: Int,
    ) {
        require(config.dataDir.isNotBlank()) {
            context.getString(R.string.error_skipi_core_data_dir_missing)
        }
        prepareGeoFiles(context, config)
        context.initializeAndroidXrayCoreEnvironment(config.dataDir)
        val hevConfig = config.hevSocks5TunnelConfig
        hevConfig?.ensureLogDirectory()
        // Core owns hev now: it needs the real TUN fd, while Xray gets 0 whenever hev is used.
        val hevTunFd = if (hevConfig != null) tunFd else 0
        fun planFor(xrayConfigJson: String) = buildCoreSessionPlanJson(
            xrayConfigJson = xrayConfigJson,
            amneziaWgConfigJson = config.amneziaWgConfigJson,
            amneziaWgSocksPort = config.amneziaWgSocksPort,
            connectionLog = config.enableAccessLog,
            hevConfigYaml = hevConfig?.toConfigYaml(),
            hevTunFd = hevTunFd,
        )
        val hasAmneziaWg = !config.amneziaWgConfigJson.isNullOrBlank() && config.amneziaWgSocksPort > 0
        var xrayConfigJson = config.xrayConfigJson
        var controller = Skipicore.newCoreController(SkipiCoreCallbackHandler())
        runCatching {
            check(!hasAmneziaWg || amneziaWgSocketProtectorConfigured) {
                "The AmneziaWG socket protector is not configured; refusing to create a VPN routing loop"
            }
            while (true) {
                controller.setStateListener(SkipiCoreStateListener())
                // Core starts AmneziaWG, waits for its SOCKS listener, then Xray, and rolls back on failure.
                val error = runCatching {
                    controller.startSession(planFor(xrayConfigJson), config.xrayTunFd(tunFd).toLong())
                }.exceptionOrNull() ?: break
                // One balancer member Core cannot build must not stop the others: drop it and start again.
                val next = xrayConfigWithoutRefusedMember(xrayConfigJson, error.message.orEmpty()) ?: throw error
                currentCoroutineContext().ensureActive()
                AppLog.warn(LogTag, "Balancer member ${next.refusedTag} is refused by Core and left out", error)
                xrayConfigJson = next.configJson
                runCatching { controller.stopLoopWithTimeout(CoreStopTimeoutMillis) }
                controller = Skipicore.newCoreController(SkipiCoreCallbackHandler())
            }
        }.onFailure { error ->
            activeAmneziaWgBridge = null
            runCatching { controller.stopLoopWithTimeout(CoreStopTimeoutMillis) }
                .onFailure { stopError ->
                    AppLog.warn(LogTag, "Failed to stop SKIPI Core after start failure", stopError)
                }
            if (error is CancellationException) throw error
            val reason = withHevDiagnostics(error.readableMessage(), hevConfig?.logPath.orEmpty())
            throw IllegalStateException(
                context.getString(R.string.error_skipi_core_start_failed, reason),
                error,
            )
        }
        coreController = controller
        activeAmneziaWgBridge = config.activeAmneziaWgBridge
    }

    /** Stops the session; Core stops AmneziaWG too and detaches a hung close after [CoreStopTimeoutMillis]. */
    fun stop() {
        activeAmneziaWgBridge = null
        val controller = coreController ?: return
        runCatching {
            controller.stopLoopWithTimeout(CoreStopTimeoutMillis)
        }.onFailure { error ->
            AppLog.error(LogTag, "Failed to stop SKIPI Core", error)
        }
        coreController = null
    }

    /** Emergency core step: ForceStop works in every state, including a hung start or stop. */
    fun forceStopCore() {
        activeAmneziaWgBridge = null
        val controller = coreController ?: return
        runCatching { controller.forceStop() }
            .onFailure { error -> AppLog.error(LogTag, "Failed to force-stop SKIPI Core", error) }
        coreController = null
    }

    /** Why leaked Core instances make the runtime dirty, or null when none leaked. */
    fun abandonedInstancesDirtyReason(): String? =
        runCatching { coreAbandonedDirtyReason(Skipicore.abandonedInstances()) }.getOrNull()

    /**
     * Emergency path, right before the process is killed: ForceStop the
     * controller, bounded to about a second on its own daemon thread so a stuck
     * native call cannot hold up the kill.
     */
    fun forceStopAbandonedCoreInstances() {
        val worker = Thread({ forceStopCore() }, "skipi-core-force-stop").apply { isDaemon = true }
        worker.start()
        try {
            worker.join(EmergencyStopStepDeadlineMillis)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        if (worker.isAlive) {
            AppLog.warn(LogTag, "Core force stop did not finish within ${EmergencyStopStepDeadlineMillis}ms")
        }
    }

    /** Connections routed since [afterSeq], as the JSON Core returns; a failure is a failed read. */
    fun readConnectionLog(afterSeq: Long): Result<String> = runCatching {
        checkNotNull(coreController) { "SKIPI Core is not running" }.readConnectionLog(afterSeq)
    }

    fun setSocketProtector(protector: (Int) -> Boolean) {
        runCatching {
            Skipicore.setAmneziaWgSocketProtector(SocketProtector { fd -> protector(fd.toInt()) })
            amneziaWgSocketProtectorConfigured = true
            AppLog.info(LogTag, "Configured the AmneziaWG socket protector")
        }.onFailure { error ->
            amneziaWgSocketProtectorConfigured = false
            AppLog.warn(LogTag, "Failed to set socket protector on Skipicore", error)
        }
    }

    /** Replaces the service-bound protector with a no-op so the native singleton no longer references the service. */
    fun clearSocketProtector() {
        runCatching { Skipicore.setAmneziaWgSocketProtector(SocketProtector { true }) }
        amneziaWgSocketProtectorConfigured = false
    }

    /** Starts the native AWG runner and its private local SOCKS listener (standalone use, e.g. latency probes). */
    fun startAmneziaWg(
        configJson: String,
        socksPort: Int,
        requireSocketProtector: Boolean = true,
    ) {
        check(!requireSocketProtector || amneziaWgSocketProtectorConfigured) {
            "The AmneziaWG socket protector is not configured; refusing to create a VPN routing loop"
        }
        if (!requireSocketProtector) {
            Skipicore.setAmneziaWgSocketProtector(SocketProtector { true })
        }
        try {
            Skipicore.startAmneziaWg(configJson, socksPort.toLong())
            AppLog.info(LogTag, "AmneziaWG started on socks port $socksPort")
        } catch (error: Throwable) {
            AppLog.error(LogTag, "Failed to start AmneziaWG", error)
            throw error
        }
    }

    fun stopAmneziaWg() {
        runCatching {
            Skipicore.stopAmneziaWg()
            AppLog.info(LogTag, "AmneziaWG stopped")
        }.onFailure { error ->
            AppLog.warn(LogTag, "Failed to stop AmneziaWG", error)
        }
    }

    internal suspend fun awaitAmneziaWgReady(
        port: Int,
        timeoutMs: Long = NativeBridgeReadinessTimeoutMillis,
    ): Boolean = awaitLocalSocksReady("AmneziaWG", port, timeoutMs)

    private suspend fun awaitLocalSocksReady(
        runtimeName: String,
        port: Int,
        timeoutMs: Long,
    ): Boolean {
        AppLog.info(LogTag, "Waiting for $runtimeName local SOCKS 127.0.0.1:$port to accept connections (timeout ${timeoutMs}ms)")
        val ready = awaitNativeBridgeReadiness(timeoutMs) {
            withContext(Dispatchers.IO) {
                try {
                    java.net.Socket().use { socket ->
                        socket.connect(
                            java.net.InetSocketAddress("127.0.0.1", port),
                            NativeBridgeSocksConnectTimeoutMillis,
                        )
                    }
                    true
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    false
                }
            }
        }
        if (ready) {
            AppLog.info(LogTag, "$runtimeName local SOCKS 127.0.0.1:$port is ready")
        } else {
            AppLog.warn(LogTag, "$runtimeName local SOCKS 127.0.0.1:$port did not become ready within ${timeoutMs}ms")
        }
        return ready
    }

    fun isRunning(): Boolean {
        return coreController?.isRunning == true
    }

    fun readMemoryStats(): String {
        return runCatching { Skipicore.readMemoryStats() }.getOrNull().orEmpty()
    }

    /** Returns Xray traffic counters without creating an Xray API socket. */
    fun queryTrafficStats(): CoreTrafficSnapshot? {
        val controller = coreController ?: return null
        return parseCoreTrafficSnapshot(controller.queryTrafficStats())
    }

    /** Packets and bytes through the TUN as hev counts them; null when Core is not running or cannot answer. */
    fun queryTunnelStats(): TunnelStats? {
        val controller = coreController ?: return null
        return runCatching { parseTunnelStats(controller.queryTunnelStats()) }.getOrNull()
    }

    fun forceFreeMemory() {
        runCatching { Skipicore.forceFreeMemory() }
    }

    fun fastSelectBestOutbound(
        configJson: String,
        candidateTags: String,
        probeUrl: String = "",
        timeoutMs: Long = 1200L,
    ): String {
        return runCatching {
            Skipicore.fastSelectBestOutbound(configJson, candidateTags, probeUrl, timeoutMs)
        }.getOrNull().orEmpty()
    }

    /**
     * Cuts the profile's geo files to the categories this config reads, from their shared sources (a few megabytes
     * instead of tens); nothing is redone when they already hold them. What cannot be served is logged: the rules
     * that read it were already left out when the config was built.
     */
    private suspend fun prepareGeoFiles(context: Context, config: VpnServiceStartConfig) = withContext(Dispatchers.IO) {
        context.geoLibrary()
        val result = prepareGeoFilesForCore(File(config.dataDir), config.xrayConfigJson) ?: return@withContext
        if (result.rebuilt.isNotEmpty()) AppLog.info(LogTag, "Geo files cut for this start: ${result.rebuilt.joinToString()}")
        if (result.unavailable.isNotEmpty()) AppLog.warn(LogTag, "Geo sources not available: ${result.unavailable.joinToString()}")
        result.missing.forEach { (file, codes) -> AppLog.warn(LogTag, "$file has no ${codes.joinToString()}") }
    }

    private const val LogTag = "SkipiCore"
}

/**
 * Waits for a native bridge's local SOCKS listener with one bounded, cancellable deadline
 * (standalone AmneziaWG latency probe; the VPN session start waits inside Core).
 */
internal suspend fun awaitNativeBridgeReadiness(
    timeoutMs: Long,
    pollIntervalMs: Long = NativeBridgeReadinessPollIntervalMillis,
    isReady: suspend () -> Boolean,
): Boolean {
    require(timeoutMs > 0) { "timeoutMs must be positive" }
    require(pollIntervalMs > 0) { "pollIntervalMs must be positive" }
    return withTimeoutOrNull<Boolean>(timeoutMs) {
        while (!isReady()) {
            delay(pollIntervalMs)
        }
        true
    } ?: false
}

private class SkipiCoreCallbackHandler : CoreCallbackHandler {
    override fun startup(): Long {
        AppLog.info("SkipiCore", "SKIPI Core started")
        return 0
    }

    override fun shutdown(): Long {
        AppLog.info("SkipiCore", "SKIPI Core stopped")
        return 0
    }

    override fun onEmitStatus(code: Long, message: String?): Long {
        val text = message.orEmpty().ifBlank { "status code: $code" }
        AppLog.info("SkipiCore", text)
        return 0
    }
}

private class SkipiCoreStateListener : StateListener {
    override fun onStateChanged(state: Long, detail: String?) {
        AppLog.info("SkipiCore", "Session state $state ${detail.orEmpty()}".trim())
    }
}

private fun Throwable.readableMessage(): String {
    return message ?: javaClass.simpleName.orEmpty()
}

/**
 * How long to wait before asking Core for new connections again: a second while a log page is open, else as slowly as
 * the other logs, since the log is collected even with the screen off. Core keeps the last 1000 connections meanwhile.
 */
internal fun connectionAccessLogPollMillis(): Long =
    CoreLogTailerPollingPolicy.intervalMillis().coerceAtLeast(ConnectionAccessLogViewerPollMillis)

private const val ConnectionAccessLogViewerPollMillis = 1_000L

private val connectionLogTimeFormat = ThreadLocal.withInitial {
    java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT)
}

internal fun formatConnectionLogTime(timeMillis: Long): String =
    connectionLogTimeFormat.get()!!.format(java.util.Date(timeMillis))

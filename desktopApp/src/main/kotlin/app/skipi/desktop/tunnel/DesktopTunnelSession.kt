// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.skipi.app.proxy.ProxyServerStopOutcome
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.desktop_core_already_connected
import app.skipi.ui.resources.desktop_core_close_proxy_failed
import app.skipi.ui.resources.desktop_core_connect_queued
import app.skipi.ui.resources.desktop_core_connecting
import app.skipi.ui.resources.desktop_core_disconnect_queued
import app.skipi.ui.resources.desktop_core_disconnecting
import app.skipi.ui.resources.desktop_core_local_tunnel_stopped
import app.skipi.ui.resources.desktop_core_proxy_restore_failed
import app.skipi.ui.resources.desktop_core_reconnect_failed
import app.skipi.ui.resources.desktop_core_reconnected
import app.skipi.ui.resources.desktop_core_reconnected_with_proxy
import app.skipi.ui.resources.desktop_core_reconnecting
import app.skipi.ui.resources.desktop_core_safe_shutdown
import app.skipi.ui.resources.desktop_core_stop_failed
import app.skipi.ui.resources.desktop_core_stopped
import app.skipi.ui.resources.desktop_core_stopped_for_deletion
import app.skipi.ui.resources.desktop_core_stopped_for_deletion_with_proxy
import app.skipi.ui.resources.desktop_core_tunnel_proxy_started
import app.skipi.ui.resources.desktop_core_tunnel_proxy_stopped
import app.skipi.ui.resources.desktop_core_tunnel_started
import app.skipi.ui.resources.desktop_core_wait_before_server_deletion
import app.skipi.ui.resources.desktop_core_wait_operation
import app.skipi.ui.resources.desktop_purpose_active_server
import app.skipi.ui.resources.desktop_purpose_servers
import app.skipi.ui.resources.desktop_reason_last_tunnel_action
import app.skipi.ui.resources.error_skipi_core_start_failed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.TunnelConnectRequest

/**
 * Observable state and serialized operations of the Desktop SKIPI Core tunnel.
 *
 * Every connect, reconnect, stop-for-deletion, backup stop and shutdown goes through
 * [operationInProgress]; [intentVersion] lets a manual action supersede a queued reconnect.
 */
internal class DesktopTunnelSession(
    private val coreController: DesktopCoreController,
    private val systemProxyManager: DesktopSystemProxyManager,
    private val readUseSystemProxy: () -> Boolean,
) {
    private lateinit var tunnel: DesktopTunnelController

    /**
     * Runs before every connect: waits for the provider geo files the profile needs and nothing serves yet (the
     * banner shows their progress). Its failure does not stop the connect.
     */
    var beforeConnect: suspend () -> Unit = {}

    // Declared before coreState so they exist for everything that reads them.
    private var operationRunning by mutableStateOf(false)

    /** Counts every claim, so a poll can tell that an operation ran while it was reading. */
    @Volatile
    private var operationsStarted = 0L

    var coreState by mutableStateOf(coreController.state())
    var coreMessage by mutableStateOf("")
    var desiredRunning by mutableStateOf(coreState.isRunning)
    var operationInProgress: Boolean
        get() = operationRunning
        set(value) {
            if (value) operationsStarted++
            operationRunning = value
        }
    // A cheap OS check: asking the host loads the 36 MB Core library on Linux and macOS, and this runs on the UI thread.
    // The recovery asks the host off it, and clears the flag when there is nothing to recover.
    var systemProxyRecoveryInProgress by mutableStateOf(isDesktopSystemProxySupported())
    var intentVersion by mutableStateOf(0L)
    var closeRequested by mutableStateOf(false)

    var pendingReconnectReason by mutableStateOf<String?>(null)
        private set

    // The reason is user-facing text; the revision is the actual event
    // identity, so two successive edits with identical text still restart.
    var pendingReconnectRevision by mutableStateOf(0L)
        private set

    fun attach(controller: DesktopTunnelController) {
        tunnel = controller
    }

    fun requestReconnect(reason: String) {
        pendingReconnectReason = reason
        pendingReconnectRevision += 1
    }

    /** Drops a queued reconnect: the tunnel was stopped deliberately. */
    private fun cancelPendingReconnect() {
        pendingReconnectReason = null
        pendingReconnectRevision += 1
    }

    /** [coreState] already holds what Core said after the stop. */
    private fun stoppedDeliberately() {
        desiredRunning = false
        intentVersion += 1
        cancelPendingReconnect()
    }

    private fun stoppedMessage(purpose: String): String = if (readUseSystemProxy()) {
        desktopText(Res.string.desktop_core_stopped_for_deletion_with_proxy, purpose)
    } else {
        desktopText(Res.string.desktop_core_stopped_for_deletion, purpose)
    }

    private suspend fun waitUntilIdle() {
        while (operationInProgress || systemProxyRecoveryInProgress) delay(50)
    }

    /** Releases a system proxy left behind by a previous run. */
    suspend fun recoverSystemProxy() {
        systemProxyRecoveryInProgress = true
        try {
            val outcome = withContext(Dispatchers.IO) {
                if (systemProxyManager.isSupportedHost()) systemProxyManager.recover() else null
            } ?: return
            outcome
                .onSuccess { recovery ->
                    if (recovery.action != DesktopSystemProxyLeaseAction.NothingToRelease) {
                        coreMessage = recovery.message
                    }
                }
                .onFailure { error ->
                    coreMessage = desktopText(Res.string.desktop_core_proxy_restore_failed, error.message.orEmpty())
                }
        } finally {
            // A cancelled recovery must not leave every later operation (and the exit) waiting for it forever.
            systemProxyRecoveryInProgress = false
        }
    }

    /** Core's state is read through a native call and under the controller's locks: never on the UI thread. */
    private suspend fun readCoreState(): DesktopCoreState = withContext(Dispatchers.IO) { coreController.state() }

    /** The same for cleanup after a failed or cancelled operation, which still has to read it. */
    private suspend fun readCoreStateForCleanup(): DesktopCoreState = withContext(NonCancellable) { readCoreState() }

    /**
     * Mirrors Core's own state, which can change without a user action (e.g. a crash). While an operation runs Core is
     * stopped and started on purpose, so nothing read then, or across one, is taken for a failure.
     */
    suspend fun observeCore() {
        var tick = 0
        while (true) {
            delay(observeCorePollMillis(coreState.isRunning, operationInProgress, pendingReconnectReason != null))
            if (operationInProgress) continue
            val operations = operationsStarted
            fun interrupted() = operationInProgress || operations != operationsStarted
            val previous = coreState
            val current = readCoreState()
            if (interrupted()) continue
            // The TUN tunnel (hev) can die while Core keeps running; nothing else would notice, and the system would
            // stay routed into an interface that carries nothing. Checked every few seconds while nothing else runs.
            if (current.isRunning && previous.isRunning && ++tick % TunnelHealthCheckTicks == 0) {
                val failure = withContext(Dispatchers.IO) {
                    checkDesktopTunnelHealth(
                        snapshot = { tunnel.snapshot() },
                        disconnect = { if (interrupted()) Result.success(Unit) else tunnel.disconnect() },
                    )
                }
                if (interrupted()) continue
                if (failure != null) {
                    val stopped = readCoreState()
                    if (interrupted()) continue
                    coreState = stopped
                    desiredRunning = false
                    intentVersion += 1
                    cancelPendingReconnect()
                    coreMessage = desktopText(Res.string.desktop_core_stopped, failure)
                    continue
                }
            }
            if (current != previous) {
                if (previous.isRunning && !current.isRunning) {
                    val snapshot = withContext(Dispatchers.IO) { tunnel.snapshot() }
                    if (interrupted()) continue
                    coreState = current
                    desiredRunning = false
                    val detail = snapshot.failure?.message.orEmpty()
                        .ifBlank { current.lastError }
                    coreMessage = desktopText(Res.string.desktop_core_stopped, detail)
                } else {
                    coreState = current
                }
            }
        }
    }

    /** Stops the tunnel so the active subscription server can be deleted. */
    suspend fun stopForActiveServerDeletion() {
        check(!operationInProgress) {
            desktopText(Res.string.desktop_core_wait_before_server_deletion)
        }
        while (systemProxyRecoveryInProgress) {
            delay(50)
        }
        check(!operationInProgress) {
            desktopText(Res.string.desktop_core_wait_before_server_deletion)
        }
        operationInProgress = true
        try {
            val stopResult = withContext(Dispatchers.IO) { tunnel.disconnect() }
            stopResult.getOrThrow()
            coreState = readCoreState()
            stoppedDeliberately()
            coreMessage = stoppedMessage(desktopText(Res.string.desktop_purpose_active_server))
        } catch (cancelled: CancellationException) {
            coreState = readCoreStateForCleanup()
            desiredRunning = coreState.isRunning
            throw cancelled
        } catch (error: Throwable) {
            coreState = readCoreStateForCleanup()
            desiredRunning = coreState.isRunning
            coreMessage = desktopText(Res.string.desktop_core_stop_failed, error.message.orEmpty())
            throw error
        } finally {
            // Read before the flag is cleared, so no other operation starts in between.
            val current = readCoreStateForCleanup()
            operationInProgress = false
            reconnectIfIntentDiverged(current)
        }
    }

    /** Runs the queued reconnect, unless a newer manual action or shutdown superseded it. */
    suspend fun runPendingReconnect(selectedProfileId: String, systemProxyEnabled: () -> Boolean) {
        val reason = pendingReconnectReason ?: return
        if (closeRequested) return
        // A manual action carries a generation.  It can supersede a queued
        // automatic reconnect even after this coroutine has started waiting.
        val operationIntentVersion = intentVersion
        val reconnectRevision = pendingReconnectRevision
        waitUntilIdle()
        if (
            closeRequested ||
            operationIntentVersion != intentVersion ||
            reconnectRevision != pendingReconnectRevision
        ) {
            return
        }
        operationInProgress = true
        try {
            val shouldRun = desiredRunning
            coreMessage = "$reason " + desktopText(
                if (shouldRun) Res.string.desktop_core_reconnecting else Res.string.desktop_core_disconnecting,
            )
            val stopFailure = withContext(Dispatchers.IO) { tunnel.disconnect() }.exceptionOrNull()
            if (stopFailure != null) {
                coreState = readCoreState()
                if (operationIntentVersion == intentVersion) {
                    desiredRunning = coreState.isRunning
                }
                coreMessage = desktopText(Res.string.desktop_core_stop_failed, stopFailure.message.orEmpty())
                return
            }
            coreState = readCoreState()
            if (
                !shouldRun ||
                closeRequested ||
                operationIntentVersion != intentVersion ||
                reconnectRevision != pendingReconnectRevision
            ) {
                // A newer reconnect request alone leaves the tunnel wanted: it runs next and connects.
                if (
                    operationIntentVersion == intentVersion &&
                    (!shouldRun || closeRequested || reconnectRevision == pendingReconnectRevision)
                ) {
                    desiredRunning = false
                    coreMessage = "$reason " + desktopText(Res.string.desktop_core_local_tunnel_stopped)
                }
                return
            }
            withContext(Dispatchers.IO) {
                runCatching { beforeConnect() }
                tunnel.connect(TunnelConnectRequest(selectedProfileId))
            }.onSuccess {
                coreState = readCoreState()
                coreMessage = "$reason " + desktopText(
                    if (systemProxyEnabled()) Res.string.desktop_core_reconnected_with_proxy else Res.string.desktop_core_reconnected,
                )
            }.onFailure { error ->
                coreState = readCoreState()
                if (operationIntentVersion == intentVersion) {
                    desiredRunning = coreState.isRunning
                }
                coreMessage = desktopText(Res.string.desktop_core_reconnect_failed, error.message.orEmpty())
            }
        } catch (cancelled: CancellationException) {
            // A newer request cancels this one mid-stop: the state it left is ours, not a crash for observeCore.
            coreState = readCoreStateForCleanup()
            throw cancelled
        } finally {
            val current = readCoreStateForCleanup()
            operationInProgress = false
            if (
                !closeRequested &&
                operationIntentVersion != intentVersion &&
                desiredRunning != current.isRunning
            ) {
                requestReconnect(desktopText(Res.string.desktop_reason_last_tunnel_action))
            } else if (
                pendingReconnectRevision == reconnectRevision &&
                pendingReconnectReason == reason
            ) {
                pendingReconnectReason = null
            }
        }
    }

    /** Stops the tunnel before exit; Core is kept running if the system proxy cannot be restored. */
    suspend fun shutDown(exitApplication: () -> Unit) {
        // Do not let a queued settings/profile reconnect race shutdown.
        pendingReconnectReason = null
        waitUntilIdle()
        operationInProgress = true
        try {
            coreMessage = desktopText(Res.string.desktop_core_safe_shutdown)
            withContext(Dispatchers.IO) { tunnel.disconnect() }
                .onSuccess {
                    coreState = readCoreState()
                    exitApplication()
                }
                .onFailure { error ->
                    coreState = readCoreState()
                    coreMessage =
                        desktopText(Res.string.desktop_core_close_proxy_failed, error.message.orEmpty())
                    closeRequested = false
                }
        } finally {
            operationInProgress = false
        }
    }

    /** Stops the tunnel ahead of a backup restore. */
    suspend fun stopForBackup(): Result<Unit> {
        // The intent is recorded first and a connect still in flight is waited for: Core is not running yet while it
        // starts, and returning at once let the tunnel come up while a restore or reset replaced its settings.
        desiredRunning = false
        intentVersion += 1
        cancelPendingReconnect()
        waitUntilIdle()
        // Claimed before the first suspension, so nothing starts between the wait and the stop.
        operationInProgress = true
        try {
            val before = readCoreState()
            if (!before.isRunning) {
                coreState = before
                return Result.success(Unit)
            }
            val result = withContext(Dispatchers.IO) { tunnel.disconnect() }
            coreState = readCoreState()
            return result.map { }
        } finally {
            operationInProgress = false
        }
    }

    /**
     * Runs a server-deletion [operation] that must stop the tunnel first. [onStopFailed] is told when the
     * stop fails after this call owns the tunnel operation.
     */
    suspend fun withServerDeletionRuntime(
        onStopFailed: (Throwable) -> Unit,
        operation: suspend (
            stopService: suspend () -> ProxyServerStopOutcome,
            applyStoppedState: () -> Unit,
            onStopFailed: suspend (Throwable) -> Unit,
        ) -> Unit,
    ) {
        var ownsTunnelOperation = false
        try {
            operation(
                {
                    while (systemProxyRecoveryInProgress) delay(50)
                    if (closeRequested || operationInProgress) {
                        ProxyServerStopOutcome.Failed(
                            IllegalStateException(desktopText(Res.string.desktop_core_wait_operation)),
                        )
                    } else {
                        operationInProgress = true
                        ownsTunnelOperation = true
                        val stopResult = try {
                            withContext(Dispatchers.IO) { tunnel.disconnect() }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            Result.failure(error)
                        }
                        stopResult.fold(
                            onSuccess = {
                                coreState = readCoreState()
                                ProxyServerStopOutcome.Stopped
                            },
                            onFailure = ProxyServerStopOutcome::Failed,
                        )
                    }
                },
                {
                    stoppedDeliberately()
                    coreMessage = stoppedMessage(desktopText(Res.string.desktop_purpose_servers))
                },
                { error ->
                    coreState = readCoreState()
                    desiredRunning = coreState.isRunning
                    coreMessage = desktopText(Res.string.desktop_core_stop_failed, error.message.orEmpty())
                    onStopFailed(error)
                },
            )
        } finally {
            if (ownsTunnelOperation) {
                val current = readCoreStateForCleanup()
                operationInProgress = false
                reconnectIfIntentDiverged(current)
            }
        }
    }

    /** A Power click: records the new intent first so it overrides an older automatic reconnect. */
    fun toggle(scope: CoroutineScope, profileId: String, systemProxyEnabled: () -> Boolean) {
        if (closeRequested) return
        // Record intent before looking at the in-flight operation.  This
        // makes a Power click stronger than an older automatic reconnect.
        desiredRunning = !desiredRunning
        intentVersion += 1
        val operationIntentVersion = intentVersion
        pendingReconnectReason = null
        if (operationInProgress) {
            coreMessage = if (desiredRunning) {
                desktopText(Res.string.desktop_core_connect_queued)
            } else {
                desktopText(Res.string.desktop_core_disconnect_queued)
            }
        } else scope.launch(start = CoroutineStart.UNDISPATCHED) {
            // Undispatched, so the flag is set before toggle returns: a double click no longer starts two operations.
            operationInProgress = true
            try {
                // A startup recovery of a leftover system proxy is still running: connecting now could have it
                // clear the proxy this connect is about to acquire. The intent is read again once it is done.
                while (systemProxyRecoveryInProgress) delay(50)
                if (desiredRunning) {
                    val before = readCoreState()
                    if (before.isRunning) {
                        coreState = before
                        coreMessage = desktopText(Res.string.desktop_core_already_connected)
                    } else {
                        coreMessage = desktopText(Res.string.desktop_core_connecting)
                        DesktopLogger.info("Tunnel", "Connecting to profile $profileId")
                        withContext(Dispatchers.IO) {
                            runCatching { beforeConnect() }
                            tunnel.connect(TunnelConnectRequest(profileId))
                        }.onSuccess {
                            coreState = readCoreState()
                            coreMessage = desktopText(
                                if (systemProxyEnabled()) Res.string.desktop_core_tunnel_proxy_started else Res.string.desktop_core_tunnel_started,
                            )
                            DesktopLogger.info("Tunnel", "Connected to in-process SKIPI Core")
                        }.onFailure { error ->
                            coreState = readCoreState()
                            if (operationIntentVersion == intentVersion) {
                                desiredRunning = coreState.isRunning
                            }
                            coreMessage = desktopText(Res.string.error_skipi_core_start_failed, error.message.orEmpty())
                            DesktopLogger.error("Tunnel", "Connection failed", error)
                        }
                    }
                } else {
                    coreMessage = desktopText(Res.string.desktop_core_disconnecting)
                    DesktopLogger.info("Tunnel", "Disconnecting tunnel")
                    withContext(Dispatchers.IO) { tunnel.disconnect() }
                        .onSuccess {
                            coreState = readCoreState()
                            if (operationIntentVersion == intentVersion) {
                                desiredRunning = false
                            }
                            coreMessage = if (systemProxyEnabled()) {
                                desktopText(Res.string.desktop_core_tunnel_proxy_stopped)
                            } else {
                                desktopText(Res.string.desktop_core_local_tunnel_stopped)
                            }
                            DesktopLogger.info("Tunnel", "Disconnected successfully")
                        }
                        .onFailure { error ->
                            coreState = readCoreState()
                            if (operationIntentVersion == intentVersion) {
                                desiredRunning = coreState.isRunning
                            }
                            coreMessage = desktopText(Res.string.desktop_core_stop_failed, error.message.orEmpty())
                            DesktopLogger.error("Tunnel", "Disconnect failed", error)
                        }
                }
            } finally {
                val current = readCoreStateForCleanup()
                operationInProgress = false
                if (
                    !closeRequested &&
                    operationIntentVersion != intentVersion &&
                    desiredRunning != current.isRunning
                ) {
                    requestReconnect(desktopText(Res.string.desktop_reason_last_tunnel_action))
                }
            }
        }
    }

    private fun reconnectIfIntentDiverged(current: DesktopCoreState) {
        if (!closeRequested && desiredRunning != current.isRunning) {
            requestReconnect(desktopText(Res.string.desktop_reason_last_tunnel_action))
        }
    }
}

/**
 * How long [DesktopTunnelSession.observeCore] waits. Only this session's operations start Core, so with Core down and
 * nothing running or queued there is nothing that can change quickly.
 */
internal fun observeCorePollMillis(running: Boolean, operationInProgress: Boolean, reconnectPending: Boolean): Long =
    if (running || operationInProgress || reconnectPending) ActiveCorePollMillis else IdleCorePollMillis

private const val ActiveCorePollMillis = 750L
private const val IdleCorePollMillis = 3_000L

/** While Core runs, the tunnel's health is read every fourth tick (3 s). */
private const val TunnelHealthCheckTicks = 4

/**
 * Reads the tunnel's snapshot while Core runs. A snapshot that failed (the TUN tunnel died under a live Core: the
 * snapshot already released the interface) also stops Core, which would otherwise keep serving nothing. Returns the
 * failure's message, or null for a healthy tunnel.
 */
internal suspend fun checkDesktopTunnelHealth(
    snapshot: suspend () -> platform.TunnelSnapshot,
    disconnect: suspend () -> Result<Unit>,
): String? {
    val current = snapshot()
    if (current.phase != platform.TunnelPhase.Failed) return null
    disconnect()
    return current.failure?.message.orEmpty()
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** REQ-26: session operations are started on the UI thread and must not call into Core from it. */
class DesktopTunnelSessionUiThreadTest {
    private class RunningNative(private val onIsRunning: () -> Unit) : DesktopCoreNative {
        override val apiVersion: String = DesktopCoreApiVersion
        override val coreVersion: String = "ui-thread-test"
        private var running = false
        override fun initializeAssets(directory: String) = Unit
        override fun createController(): Long = 7L
        override fun destroyController(handle: Long) { running = false }
        override fun start(handle: Long, configJson: String, tunFd: Long) { running = true }
        override fun stop(handle: Long) { running = false }
        override fun isRunning(handle: Long): Boolean { onIsRunning(); return running }
        override fun queryTrafficStats(handle: Long): String = "{}"
        override fun measureDelay(handle: Long, targetUrl: String): Long = 1L
        override fun readMemoryStats(): String = "{}"
        override fun forceFreeMemory() = Unit
        override fun close() = Unit
    }

    private object NoSystemProxy : DesktopSystemProxyManager {
        override fun isSupportedHost(): Boolean = false
        override fun acquire(endpoints: DesktopSystemProxyEndpoints) =
            Result.success(DesktopSystemProxyLeaseResult(DesktopSystemProxyLeaseAction.Acquired))
        override fun release() = Result.success(DesktopSystemProxyLeaseResult(DesktopSystemProxyLeaseAction.Released))
        override fun recover() =
            Result.success(DesktopSystemProxyLeaseResult(DesktopSystemProxyLeaseAction.NothingToRelease))
        override fun forceClear() = Result.success(Unit)
    }

    @Test
    fun stoppingForTheActiveServersDeletionReadsCoreOffTheUiThread() =
        assertCoreNotCalledOnUiThread { session -> session.stopForActiveServerDeletion() }

    @Test
    fun stoppingForABackupReadsCoreOffTheUiThread() =
        assertCoreNotCalledOnUiThread { session -> session.stopForBackup().getOrThrow() }

    @Test
    fun shuttingDownReadsCoreOffTheUiThread() =
        assertCoreNotCalledOnUiThread { session -> session.shutDown {} }

    private fun assertCoreNotCalledOnUiThread(operation: suspend (DesktopTunnelSession) -> Unit) = runBlocking<Unit> {
        val calledOn = CopyOnWriteArrayList<String>()
        val runtime = DesktopCoreRuntime(
            directory = Path.of("assets"),
            library = Path.of("runtime", "libskipicore.so"),
            geoIp = Path.of("assets", "geoip.dat"),
            geoSite = Path.of("assets", "geosite.dat"),
        )
        val core = DesktopCoreController(
            runtimeProvider = { Result.success(runtime) },
            nativeLoader = { RunningNative { calledOn += Thread.currentThread().name } },
        )
        core.start("{}").getOrThrow()
        val session = DesktopTunnelSession(core, NoSystemProxy) { false }
        // Core itself stays running behind this fake tunnel, so every state read reaches the native call.
        session.attach(
            DesktopTunnelController(
                configForProfile = { Result.success("{}") },
                startCore = { Result.success(DesktopCoreState(isRunning = true)) },
                stopCore = { Result.success(DesktopCoreState(isRunning = false)) },
                coreState = { DesktopCoreState(isRunning = true) },
            ),
        )
        val uiThread = Executors.newSingleThreadExecutor { task -> Thread(task, "fake-ui-thread") }
        try {
            // A new session waits for the startup proxy recovery before any operation; run it, as the app does.
            withTimeout(OperationTimeoutMillis) { session.recoverSystemProxy() }
            calledOn.clear()
            withTimeout(OperationTimeoutMillis) {
                withContext(uiThread.asCoroutineDispatcher()) { operation(session) }
            }
        } finally {
            uiThread.shutdown()
        }

        // Thread names may carry a coroutine suffix in debug mode, hence the prefix match.
        assertTrue(calledOn.isNotEmpty(), "the operation never read Core's state")
        assertEquals(emptyList(), calledOn.filter { it.startsWith("fake-ui-thread") })
    }

    private companion object {
        const val OperationTimeoutMillis = 10_000L
    }
}

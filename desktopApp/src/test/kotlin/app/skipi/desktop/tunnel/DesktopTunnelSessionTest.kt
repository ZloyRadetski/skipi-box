// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopTunnelSessionTest {
    private class FakeNative(
        private val onIsRunning: () -> Unit = {},
        private val onStop: () -> Unit = {},
    ) : DesktopCoreNative {
        override val apiVersion: String = DesktopCoreApiVersion
        override val coreVersion: String = "session-test"
        @Volatile private var running = false
        val starts = java.util.concurrent.atomic.AtomicInteger()
        fun crash() { running = false }
        override fun initializeAssets(directory: String) = Unit
        override fun createController(): Long = 7L
        override fun destroyController(handle: Long) { running = false }
        override fun start(handle: Long, configJson: String, tunFd: Long) { starts.incrementAndGet(); running = true }
        override fun stop(handle: Long) { onStop(); running = false }
        override fun isRunning(handle: Long): Boolean { onIsRunning(); return running }
        override fun queryTrafficStats(handle: Long): String = "{}"
        override fun measureDelay(handle: Long, targetUrl: String): Long = 1L
        override fun readMemoryStats(): String = "{}"
        override fun forceFreeMemory() = Unit
        override fun startAmneziaWg(configJson: String, socksPort: Int) = Unit
        override fun stopAmneziaWg() = Unit
        override fun close() = Unit
    }

    private val runtime = DesktopCoreRuntime(
        directory = Path.of("assets"),
        library = Path.of("runtime", "libskipicore.so"),
        geoIp = Path.of("assets", "geoip.dat"),
        geoSite = Path.of("assets", "geosite.dat"),
    )

    private fun controller(native: DesktopCoreNative = FakeNative()) =
        DesktopCoreController(runtimeProvider = { Result.success(runtime) }, nativeLoader = { native })

    private class FakeProxyManager(
        private val supported: () -> Boolean = { true },
        private val onRecover: () -> Unit = {},
    ) : DesktopSystemProxyManager {
        val supportedCalls = CopyOnWriteArrayList<String>()
        override fun isSupportedHost(): Boolean { supportedCalls += Thread.currentThread().name; return supported() }
        override fun acquire(endpoints: DesktopSystemProxyEndpoints) =
            Result.success(DesktopSystemProxyLeaseResult(DesktopSystemProxyLeaseAction.Acquired))
        override fun release() = Result.success(DesktopSystemProxyLeaseResult(DesktopSystemProxyLeaseAction.Released))
        override fun recover(): Result<DesktopSystemProxyLeaseResult> {
            onRecover()
            return Result.success(DesktopSystemProxyLeaseResult(DesktopSystemProxyLeaseAction.NothingToRelease))
        }
        override fun forceClear() = Result.success(Unit)
    }

    @Test
    fun creatingTheSessionDoesNotAskTheHostForProxySupport() {
        // On Linux and macOS that question loads the 36 MB Core library, and the session is built on the UI thread.
        val manager = FakeProxyManager()

        val session = DesktopTunnelSession(controller(), manager) { false }

        assertTrue(manager.supportedCalls.isEmpty(), "asked on ${manager.supportedCalls}")
        assertEquals(isDesktopSystemProxySupported(), session.systemProxyRecoveryInProgress)
    }

    @Test
    fun theRecoveryAsksTheHostOffTheCallingThread() = runBlocking<Unit> {
        val manager = FakeProxyManager()
        val session = DesktopTunnelSession(controller(), manager) { false }
        val caller = Thread.currentThread().name

        session.recoverSystemProxy()

        assertEquals(1, manager.supportedCalls.size)
        assertTrue(manager.supportedCalls.single() != caller, "asked on the caller thread $caller")
        assertFalse(session.systemProxyRecoveryInProgress)
    }

    @Test
    fun aConnectWaitsForTheStartupProxyRecoveryToFinish() = runBlocking<Unit> {
        val events = CopyOnWriteArrayList<String>()
        val recoverStarted = CountDownLatch(1)
        val releaseRecover = CountDownLatch(1)
        val manager = FakeProxyManager(onRecover = {
            events += "recover begins"
            recoverStarted.countDown()
            releaseRecover.await(10, TimeUnit.SECONDS)
            events += "recover ends"
        })
        val session = DesktopTunnelSession(controller(), manager) { false }
        session.attach(
            DesktopTunnelController(
                configForProfile = { Result.success("{}") },
                startCore = { events += "connect"; Result.success(DesktopCoreState(isRunning = true)) },
                stopCore = { Result.success(DesktopCoreState(isRunning = false)) },
                coreState = { DesktopCoreState(isRunning = false) },
            ),
        )
        val scope = CoroutineScope(Dispatchers.Default)
        val recovery = scope.launch { session.recoverSystemProxy() }
        assertTrue(recoverStarted.await(10, TimeUnit.SECONDS))

        session.toggle(scope, "profile") { false }
        delay(300)
        assertFalse("connect" in events, "the connect ran during the recovery: $events")
        releaseRecover.countDown()
        withTimeout(10_000) { while ("connect" !in events) delay(20) }
        recovery.join()

        assertEquals(listOf("recover begins", "recover ends", "connect"), events.toList())
    }

    @Test
    fun theCoreStateIsPolledOffTheUiThread() = runBlocking<Unit> {
        val uiThread = Executors.newSingleThreadExecutor { task -> Thread(task, "fake-ui-thread") }
        val polledOn = CopyOnWriteArrayList<String>()
        val core = controller(FakeNative(onIsRunning = { polledOn += Thread.currentThread().name }))
        core.start("{}").getOrThrow()
        val session = DesktopTunnelSession(core, FakeProxyManager(supported = { false })) { false }
        polledOn.clear()

        val observing = CoroutineScope(uiThread.asCoroutineDispatcher()).launch { session.observeCore() }
        delay(1_100)
        observing.cancel()
        uiThread.shutdownNow()

        assertTrue(polledOn.isNotEmpty(), "the poll never ran")
        assertFalse("fake-ui-thread" in polledOn, "Core was polled on the UI thread: $polledOn")
    }

    /** A connected session on a single "UI" thread, with observeCore polling beside whatever the test does. */
    private inner class Connected(
        onStop: () -> Unit = {},
        tun: Boolean = false,
        tunRunning: () -> Boolean = { true },
    ) : AutoCloseable {
        val native = FakeNative(onStop = onStop)
        private val core = controller(native)
        private val uiThread = Executors.newSingleThreadExecutor { task -> Thread(task, "fake-ui-thread") }
        val ui = CoroutineScope(uiThread.asCoroutineDispatcher())
        val session: DesktopTunnelSession

        init {
            val tunnel = DesktopTunnelController(
                configForProfile = { Result.success("{}") },
                startCore = { core.start(it.configuration) },
                stopCore = core::stop,
                coreState = core::state,
                tunMode = { tun },
                openTunForCore = { Result.success(-1) },
                tunRunning = tunRunning,
            )
            runBlocking { tunnel.connect(platform.TunnelConnectRequest("profile")).getOrThrow() }
            session = DesktopTunnelSession(core, FakeProxyManager(supported = { false })) { false }
            session.systemProxyRecoveryInProgress = false
            session.attach(tunnel)
            ui.launch { session.observeCore() }
        }

        fun reconnect() = ui.launch { session.runPendingReconnect("profile") { false } }

        fun requestReconnect() = runBlocking { ui.launch { session.requestReconnect("settings") }.join() }

        override fun close() {
            runBlocking { ui.coroutineContext[Job]?.cancelAndJoin() ?: Unit }
            uiThread.shutdownNow()
        }
    }

    /** Blocks the first call until [release]. */
    private class Gate {
        val entered = CountDownLatch(1)
        private val open = CountDownLatch(1)
        fun pass() {
            entered.countDown()
            open.await(20, TimeUnit.SECONDS)
        }
        fun awaitEntry() = assertTrue(entered.await(20, TimeUnit.SECONDS), "never reached")
        fun release() = open.countDown()
    }

    private suspend fun DesktopTunnelSession.awaitNotRunning() =
        withTimeout(10_000) { while (coreState.isRunning) delay(20) }

    @Test
    fun aPollDuringAPlannedReconnectIsNotTakenForACrash() = runBlocking<Unit> {
        val stop = Gate()
        Connected(onStop = stop::pass).use { connected ->
            connected.requestReconnect()
            val reconnect = connected.reconnect()
            stop.awaitEntry()
            delay(1_900)

            stop.release()
            reconnect.join()
            delay(300)
            assertTrue(connected.session.desiredRunning, "the planned stop was recorded as a crash")
            assertTrue(connected.session.coreState.isRunning)
            assertEquals(2, connected.native.starts.get())
        }
    }

    @Test
    fun aNewerReconnectQueuedDuringAStopStillConnects() = runBlocking<Unit> {
        val stop = Gate()
        Connected(onStop = stop::pass).use { connected ->
            connected.requestReconnect()
            val first = connected.reconnect()
            stop.awaitEntry()
            connected.requestReconnect()
            stop.release()
            first.join()
            connected.reconnect().join()

            assertTrue(connected.session.desiredRunning)
            assertTrue(connected.session.coreState.isRunning)
            assertEquals(2, connected.native.starts.get())
        }
    }

    @Test
    fun aCancelledReconnectIsNotTakenForACrashBeforeTheNewerOneRuns() = runBlocking<Unit> {
        val stop = Gate()
        Connected(onStop = stop::pass).use { connected ->
            connected.requestReconnect()
            val first = connected.reconnect()
            stop.awaitEntry()
            // What the app's LaunchedEffect does for a newer request: cancel, then start again.
            connected.requestReconnect()
            first.cancel()
            stop.release()
            first.join()
            delay(1_900)

            assertTrue(connected.session.desiredRunning, "the planned stop was recorded as a crash")
            connected.reconnect().join()
            assertTrue(connected.session.coreState.isRunning)
        }
    }

    @Test
    fun aRealCrashWithNothingRunningTurnsTheTunnelOff() = runBlocking<Unit> {
        Connected().use { connected ->
            connected.native.crash()
            connected.session.awaitNotRunning()
            delay(200)

            assertFalse(connected.session.desiredRunning)
        }
    }

    @Test
    fun aCrashRightAfterAnOperationEndsIsStillHandled() = runBlocking<Unit> {
        Connected().use { connected ->
            connected.requestReconnect()
            connected.reconnect().join()
            connected.native.crash()
            connected.session.awaitNotRunning()
            delay(200)

            assertFalse(connected.session.desiredRunning)
        }
    }

    @Test
    fun aHealthFailureReadWhileAReconnectStartsDoesNotCancelIt() = runBlocking<Unit> {
        val health = Gate()
        val healthy = java.util.concurrent.atomic.AtomicBoolean(true)
        val tunRunning = {
            if (healthy.getAndSet(true)) true else { health.pass(); false }
        }
        Connected(tun = true, tunRunning = tunRunning).use { connected ->
            healthy.set(false)
            health.awaitEntry()
            connected.requestReconnect()
            val reconnect = connected.reconnect()
            delay(200)
            health.release()
            reconnect.join()
            delay(200)

            assertTrue(connected.session.desiredRunning, "the health check overrode the running reconnect")
            assertTrue(connected.session.coreState.isRunning)
        }
    }

    @Test
    fun observeCoreTicksSlowlyOnlyWhenThereIsNothingToWatch() {
        assertEquals(750L, observeCorePollMillis(running = true, operationInProgress = false, reconnectPending = false))
        assertEquals(750L, observeCorePollMillis(running = false, operationInProgress = true, reconnectPending = false))
        assertEquals(750L, observeCorePollMillis(running = false, operationInProgress = false, reconnectPending = true))
        assertEquals(3_000L, observeCorePollMillis(running = false, operationInProgress = false, reconnectPending = false))
    }
}

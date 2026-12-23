// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.widgets

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import data.AndroidAppStateStore
import engine.stats.CoreTrafficStatsSampler
import engine.stats.ProxyTrafficStatsRuntime
import engine.stats.ProxyTrafficStatsRuntimeStore
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import platform.CoreTrafficBytes
import platform.CoreTrafficSnapshot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProxyWidgetRuntimeTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val originalQuery = CoreTrafficStatsSampler.queryTrafficStats
    private val bytes = AtomicLong()

    @Volatile
    private var widgets = false

    @Before
    fun runningTunnel() {
        CoreTrafficStatsSampler.queryTrafficStats = {
            val total = CoreTrafficBytes(uplink = bytes.addAndGet(100_000L), downlink = bytes.get())
            CoreTrafficSnapshot(inbound = mapOf("socks-in" to total), outbound = mapOf("proxy" to total))
        }
        WidgetSpeedStore.clear(context)
        AndroidAppStateStore.get(context).update {
            it.copy(proxyRunning = true, trafficStatsNotificationRefreshIntervalSeconds = 10)
        }
        ProxyTrafficStatsRuntimeStore.write(context, ProxyTrafficStatsRuntime(serverName = "example", startedAtElapsedRealtime = 1_000L))
    }

    @After
    fun cleanup() {
        scope.cancel()
        await("the lease is closed") { CoreTrafficStatsSampler.leaseCount == 0 }
        ProxyTrafficStatsRuntimeStore.clear(context)
        AndroidAppStateStore.get(context).update {
            it.copy(proxyRunning = false, trafficStatsNotificationRefreshIntervalSeconds = 2)
        }
        CoreTrafficStatsSampler.queryTrafficStats = originalQuery
    }

    @Test
    fun theLeaseFollowsTheWidgetsBeingPlacedAndRemoved() {
        val runtime = runtime().apply { start() }
        Thread.sleep(300)
        assertEquals(0, CoreTrafficStatsSampler.leaseCount)

        widgets = true
        runtime.onWidgetsChanged()
        await("the first widget takes a lease") { CoreTrafficStatsSampler.leaseCount == 1 }

        widgets = false
        runtime.onWidgetsChanged()
        await("the last widget releases it") { CoreTrafficStatsSampler.leaseCount == 0 }
    }

    @Test
    fun theWidgetLeaseKeepsTheUsersInterval() {
        widgets = true
        runtime().start()
        await("lease") { CoreTrafficStatsSampler.leaseCount == 1 }

        await("the user's interval, and no demand for the fastest polling") {
            val policy = CoreTrafficStatsSampler.currentPollingPolicy()
            !policy.hasDefaultFrequencyConsumer && policy.passiveIntervalMillis == 10_000L
        }
    }

    @Test
    fun speedIsNotWrittenWithTheScreenOffAndIsWrittenWhenItTurnsOn() {
        val power = context.getSystemService(PowerManager::class.java)
        shadowOf(power).turnScreenOn(false)
        widgets = true
        runtime().start()
        await("lease") { CoreTrafficStatsSampler.leaseCount == 1 }
        // Two screen-off reads: the second has a delta to write.
        await("first read") { bytes.get() > 0L }
        Thread.sleep(200)
        CoreTrafficStatsSampler.onScreenTurnedOn()
        await("second read") { bytes.get() > 100_000L }
        Thread.sleep(200)
        assertNull(WidgetSpeedStore.read(context))

        shadowOf(power).turnScreenOn(true)
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        shadowOf(Looper.getMainLooper()).idle()

        await("a fresh sample") { WidgetSpeedStore.read(context) != null }
    }

    private fun runtime() = ProxyWidgetRuntime(
        context = context,
        scope = scope,
        hasPlacedWidgets = { widgets },
        renderWidgets = {},
        pushTraffic = {},
    )

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(what, condition())
    }
}

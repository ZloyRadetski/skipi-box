// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import app.R
import engine.vpn.VpnForegroundNotification
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import platform.CoreTrafficSnapshot

/** The background work behind the traffic notification: nothing is redrawn or read without a reason. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProxyTrafficBackgroundWorkTest {
    private val controller by lazy { Robolectric.buildService(ProxyTrafficStatsService::class.java).create() }
    private val service get() = controller.get()
    private val queries = AtomicInteger()
    private val originalQuery = CoreTrafficStatsSampler.queryTrafficStats

    @Before
    fun countCounterReads() {
        CoreTrafficStatsSampler.queryTrafficStats = {
            queries.incrementAndGet()
            CoreTrafficSnapshot(inbound = emptyMap(), outbound = emptyMap())
        }
    }

    @After
    fun cleanup() {
        ProxyTrafficStatsRuntimeStore.clear(service)
        controller.destroy()
        CoreTrafficStatsSampler.queryTrafficStats = originalQuery
    }

    @Test
    fun theSystemTimerCountsTheConnectionTimeOfARunningTunnel() {
        show(running())

        val notification = shown()!!
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        val label = service.getString(R.string.proxy_traffic_stats_notification_duration, "").trim()
        assertFalse(notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains(label))
    }

    @Test
    fun anUnchangedNotificationIsNotPostedAgain() {
        show(running())
        val first = shown()

        screenOn()

        assertSame(first, shown())
    }

    @Test
    fun aNotificationReplacedByAnotherOwnerIsRestored() {
        show(running())
        val placeholder = Notification.Builder(service, VpnForegroundNotification.ChannelId)
            .setSmallIcon(R.drawable.ic_qs_proxy)
            .build()
        manager().notify(VpnForegroundNotification.NotificationId, placeholder)

        screenOn()

        assertNotSame(placeholder, shown())
    }

    @Test
    fun aRestartedServiceDoesNotShowATunnelThatNoLongerRuns() {
        ProxyTrafficStatsRuntimeStore.write(service, running())

        service.onStartCommand(null, 0, 1)

        assertNull(shown())
    }

    @Test
    fun aRestartedServiceKeepsThePausedNotification() {
        ProxyTrafficStatsRuntimeStore.write(service, running().copy(paused = true, pausedAtElapsedRealtime = 2_000L))

        service.onStartCommand(null, 0, 1)

        assertEquals(
            service.getString(R.string.proxy_traffic_stats_notification_paused),
            shown()!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString(),
        )
    }

    @Test
    fun theSamplerReadsAtOnceWhenTheScreenTurnsOn() {
        val power = service.getSystemService(PowerManager::class.java)
        shadowOf(power).turnScreenOn(false)
        ProxyTrafficStatsRuntimeStore.write(service, running())
        CoreTrafficStatsSampler.acquire(service).use {
            awaitQueries(1)
            // Let the loop reach its long screen-off wait.
            Thread.sleep(200)
            val before = queries.get()

            shadowOf(power).turnScreenOn(true)
            CoreTrafficStatsSampler.onScreenTurnedOn()

            awaitQueries(before + 1)
        }
    }

    @Test
    fun aPassiveConsumerNeverSpeedsUpThePollingTheUserChose() {
        assertEquals(10_000L, interval(traffic = true, requested = 10_000L, passive = 10_000L))
        assertEquals(10_000L, interval(traffic = true, passive = 10_000L))
        // A passive consumer does not make polling faster than the ordinary cadence either.
        assertEquals(2_000L, interval(traffic = true, passive = 1_000L))
        assertEquals(5_000L, interval(traffic = false, passive = 2_000L))
        // A visible screen of the app still gets the ordinary cadence.
        assertEquals(2_000L, interval(traffic = true, default = true, passive = 10_000L))
        assertEquals(30_000L, interval(traffic = true, passive = 10_000L, screenOn = false))
    }

    private fun interval(
        traffic: Boolean,
        requested: Long? = null,
        default: Boolean = false,
        passive: Long? = null,
        screenOn: Boolean = true,
    ) = samplerPollIntervalMillis(screenOn, traffic, requested, default, passive)

    private fun awaitQueries(count: Int) {
        val deadline = System.currentTimeMillis() + 5_000
        while (queries.get() < count && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue("counters read ${queries.get()} times, expected $count", queries.get() >= count)
    }

    private fun running() = ProxyTrafficStatsRuntime(serverName = "example", startedAtElapsedRealtime = 1_000L)

    private fun show(runtime: ProxyTrafficStatsRuntime) {
        ProxyTrafficStatsRuntimeStore.write(service, runtime)
        service.onStartCommand(
            Intent(service, ProxyTrafficStatsService::class.java).setAction("app.action.START_PROXY_TRAFFIC_STATS"),
            0,
            1,
        )
    }

    private fun screenOn() {
        service.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun manager() = service.getSystemService(NotificationManager::class.java)

    private fun shown(): Notification? = shadowOf(manager()).getNotification(VpnForegroundNotification.NotificationId)
}

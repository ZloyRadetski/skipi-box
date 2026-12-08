// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import app.R
import data.AndroidAppStateStore
import engine.vpn.VpnForegroundNotification
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Turning traffic statistics off hides the numbers, never the Pause and Disconnect buttons. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProxyTrafficNotificationWithoutStatsTest {
    private val controller by lazy { Robolectric.buildService(ProxyTrafficStatsService::class.java).create() }
    private val service get() = controller.get()

    @Before
    fun statsOff() {
        AndroidAppStateStore.get(service).update { it.copy(enableTrafficStatsNotification = false) }
    }

    @After
    fun cleanup() {
        AndroidAppStateStore.get(service).update { it.copy(enableTrafficStatsNotification = true) }
        ProxyTrafficStatsRuntimeStore.clear(service)
        controller.destroy()
    }

    @Test
    fun aRunningTunnelKeepsPauseAndDisconnectWithoutTrafficNumbers() {
        ProxyTrafficStatsRuntimeStore.write(service, ProxyTrafficStatsRuntime(serverName = "example", startedAtElapsedRealtime = 1_000L))

        service.onStartCommand(Intent(service, ProxyTrafficStatsService::class.java).setAction("app.action.START_PROXY_TRAFFIC_STATS"), 0, 1)

        val notification = shown()!!
        assertEquals(
            listOf(
                service.getString(R.string.proxy_traffic_stats_notification_pause),
                service.getString(R.string.proxy_traffic_stats_notification_disconnect),
            ),
            notification.actions.map { it.title.toString() },
        )
        assertEquals(service.getString(R.string.quick_settings_tile_running), notification.text())
        assertEquals(null, notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
    }

    @Test
    fun aPausedTunnelOffersResumeAndDisconnect() {
        ProxyTrafficStatsRuntimeStore.write(service, ProxyTrafficStatsRuntime(serverName = "example", startedAtElapsedRealtime = 1_000L))
        service.onStartCommand(Intent(service, ProxyTrafficStatsService::class.java).setAction("app.action.START_PROXY_TRAFFIC_STATS"), 0, 1)

        service.onStartCommand(Intent(service, ProxyTrafficStatsService::class.java).setAction("app.action.PAUSE_PROXY_FROM_NOTIFICATION"), 0, 2)

        val notification = shown()!!
        assertEquals(service.getString(R.string.proxy_traffic_stats_notification_paused), notification.text())
        assertEquals(
            listOf(
                service.getString(R.string.proxy_traffic_stats_notification_resume),
                service.getString(R.string.proxy_traffic_stats_notification_disconnect),
            ),
            notification.actions.map { it.title.toString() },
        )
    }

    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    private fun shown(): Notification? = shadowOf(service.getSystemService(NotificationManager::class.java))
        .getNotification(VpnForegroundNotification.NotificationId)
}

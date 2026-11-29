// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import app.R
import engine.vpn.VpnForegroundNotification
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProxyTrafficStatsPauseRaceTest {
    private val controller by lazy { Robolectric.buildService(ProxyTrafficStatsService::class.java).create() }
    private val service get() = controller.get()

    @After
    fun cleanup() {
        ProxyTrafficStatsRuntimeStore.clear(service)
        controller.destroy()
    }

    /**
     * The polling job runs off the main thread, so a sample it already took can be published after Pause. The
     * test publishes that late sample directly, through the private publisher.
     */
    @Test
    fun aSampleStillInFlightDoesNotReplaceThePausedNotification() {
        val running = ProxyTrafficStatsRuntime(serverName = "example", startedAtElapsedRealtime = 1_000L)
        ProxyTrafficStatsRuntimeStore.write(service, running)
        service.onStartCommand(
            Intent(service, ProxyTrafficStatsService::class.java)
                .setAction("app.action.PAUSE_PROXY_FROM_NOTIFICATION"),
            0,
            1,
        )
        val pausedText = service.getString(R.string.proxy_traffic_stats_notification_paused)
        assertEquals(pausedText, shownText())

        val publish = ProxyTrafficStatsService::class.java.declaredMethods
            .single { it.name == "publishNotification" }
        publish.isAccessible = true
        publish.invoke(
            service,
            running,
            XrayTrafficSessionSample(XrayTrafficBytes(1L, 1L), XrayTrafficBytes(1L, 1L)),
            false,
        )

        assertEquals(pausedText, shownText())
        assertFalse("the service stays in the foreground", shadowOf(service).isForegroundStopped)
    }

    private fun shownText(): String? {
        val manager = service.getSystemService(NotificationManager::class.java)
        return shadowOf(manager)
            .getNotification(VpnForegroundNotification.NotificationId)
            ?.extras
            ?.getCharSequence(Notification.EXTRA_TEXT)
            ?.toString()
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

import android.app.Application
import android.content.Context
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Link merging keeps Wi-Fi and mobile data requested, and the wake lock keeps the CPU awake: neither may survive
 * the service instance that holds them. The fields are private, so they are reached by name.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SkipiVpnServiceReleaseTest {
    private val scope = CoroutineScope(Dispatchers.Default)

    @After
    fun cleanup() {
        field("tunnelOwner").set(null, null)
        scope.cancel()
    }

    @Test
    fun anEmergencyStopStopsLinkMerging() {
        val service = service()
        service.write("multilink", multilink(service))

        val actionsClass = Class.forName("engine.vpn.SkipiVpnService\$EmergencyActions")
        val constructor = actionsClass.declaredConstructors.single { it.parameterCount == 1 }
        constructor.isAccessible = true
        val actions = constructor.newInstance(service) as EmergencyStopActions
        actions.markStoppedAndPersistIntent()

        assertNull(service.read("multilink"))
    }

    @Test
    fun destroyingAnInstanceThatNoLongerOwnsTheTunnelReleasesWhatItHolds() {
        val old = service()
        val newer = service()
        field("tunnelOwner").set(null, newer)
        val wakeLock = (old.getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "skipi:test")
        wakeLock.acquire()
        old.write("wakeLock", wakeLock)
        old.write("multilink", multilink(old))

        old.onDestroy()
        val deadline = System.currentTimeMillis() + 5_000
        while ((wakeLock.isHeld || old.read("multilink") != null) && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }

        assertNull(old.read("multilink"))
        assertFalse(wakeLock.isHeld)
    }

    private fun service(): SkipiVpnService = Robolectric.buildService(SkipiVpnService::class.java).get()

    private fun multilink(context: Context) = AndroidMultilink(context, scope, emptyFlow())

    private fun field(name: String) = SkipiVpnService::class.java.getDeclaredField(name).apply { isAccessible = true }

    private fun SkipiVpnService.write(name: String, value: Any?) = field(name).set(this, value)

    private fun SkipiVpnService.read(name: String): Any? = field(name).get(this)
}

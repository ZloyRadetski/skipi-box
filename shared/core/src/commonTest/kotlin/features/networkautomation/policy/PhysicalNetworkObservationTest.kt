// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.networkautomation.policy

import features.networkautomation.engine.PhysicalNetworkAvailabilityTracker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhysicalNetworkObservationTest {
    private val tracker = PhysicalNetworkAvailabilityTracker<Int>()

    @Test
    fun onlyAChangedObservationAsksForEvaluation() {
        assertTrue(tracker.recordObservation(1, "wifi", isWifi = true, wifiSsid = "Home"))
        assertFalse(tracker.recordObservation(1, "wifi", isWifi = true, wifiSsid = "Home"))
        assertFalse(tracker.recordObservation(1, "wifi", isWifi = true, wifiSsid = null))
        assertTrue(tracker.recordObservation(1, "wifi validated", isWifi = true, wifiSsid = null))
        assertTrue(tracker.recordObservation(1, "wifi validated", isWifi = true, wifiSsid = "Office"))
        assertTrue(tracker.recordObservation(2, "cellular", isWifi = false, wifiSsid = null))
    }

    @Test
    fun aLostNetworkTakesItsSsidAndItsHistoryWithIt() {
        tracker.recordObservation(1, "wifi", isWifi = true, wifiSsid = "Home")
        assertEquals("Home", tracker.wifiSsid())

        tracker.markLost(1)

        assertNull(tracker.wifiSsid())
        assertTrue(tracker.recordObservation(1, "wifi", isWifi = true, wifiSsid = null))
    }

    @Test
    fun whileTwoWifiNetworksOverlapNoNameIsTakenFromTheWrongOne() {
        tracker.recordObservation(1, "wifi", isWifi = true, wifiSsid = "Home")
        tracker.recordObservation(2, "wifi", isWifi = true, wifiSsid = null)
        assertNull(tracker.wifiSsid())

        tracker.recordObservation(2, "wifi", isWifi = true, wifiSsid = "Office")
        assertNull(tracker.wifiSsid())

        tracker.markLost(1)
        assertEquals("Office", tracker.wifiSsid())
    }

    @Test
    fun aMobileNetworkBesideTheWifiDoesNotHideItsName() {
        tracker.recordObservation(1, "wifi", isWifi = true, wifiSsid = "Home")
        tracker.recordObservation(2, "cellular", isWifi = false, wifiSsid = null)
        assertEquals("Home", tracker.wifiSsid())
    }

    @Test
    fun clearForgetsEverything() {
        tracker.recordObservation(1, "wifi", isWifi = true, wifiSsid = "Home")

        tracker.clear()

        assertNull(tracker.wifiSsid())
        assertTrue(tracker.recordObservation(1, "wifi", isWifi = true, wifiSsid = "Home"))
    }
}

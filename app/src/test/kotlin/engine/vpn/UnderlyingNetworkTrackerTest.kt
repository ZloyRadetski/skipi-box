// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

/** Signal-strength callbacks come every few seconds; the system is told the tunnel's network only when it changes. */
class UnderlyingNetworkTrackerTest {
    private val told = mutableListOf<String?>()
    private val tracker = UnderlyingNetworkTracker<String>()

    private fun update(network: String?, accepted: Boolean = true) = tracker.update(network) { told += it; accepted }

    @Test
    fun theSameNetworkIsToldOnce() {
        repeat(5) { update("wifi") }
        assertEquals(listOf<String?>("wifi"), told)
    }

    @Test
    fun anotherNetworkAndALossAreTold() {
        update("wifi"); update(null); update(null); update("mobile")
        assertEquals(listOf("wifi", null, "mobile"), told)
    }

    @Test
    fun aRefusedUpdateIsToldAgain() {
        update("wifi", accepted = false); update("wifi")
        assertEquals(listOf<String?>("wifi", "wifi"), told)
    }

    @Test
    fun aNewTunnelIsToldAgain() {
        update("wifi"); tracker.reset(); update("wifi")
        assertEquals(listOf<String?>("wifi", "wifi"), told)
    }
}

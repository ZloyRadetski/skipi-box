// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhysicalNetworkHandoverTrackerTest {
    @Test
    fun `initial network and duplicate callback do not reload runtime`() {
        val tracker = PhysicalNetworkHandoverTracker<String>()

        tracker.reset("wifi")

        assertFalse(tracker.observe("wifi"))
        assertFalse(tracker.observe("wifi"))
    }

    @Test
    fun `wifi to cellular requests exactly one runtime reload`() {
        val tracker = PhysicalNetworkHandoverTracker<String>()
        tracker.reset("wifi")

        assertTrue(tracker.observe("cellular"))
        tracker.acknowledgeRecovery("cellular")
        assertFalse(tracker.observe("cellular"))
    }

    @Test
    fun `deferred recovery remains pending until the service acknowledges it`() {
        val tracker = PhysicalNetworkHandoverTracker<String>()
        tracker.reset("wifi")

        assertTrue(tracker.observe("cellular"))
        assertTrue(tracker.hasPendingRecovery("cellular"))
        assertFalse(tracker.observe("cellular"))
        assertTrue(tracker.hasPendingRecovery("cellular"))

        tracker.acknowledgeRecovery("cellular")

        assertFalse(tracker.hasPendingRecovery("cellular"))
    }

    @Test
    fun `losing an upstream clears a deferred recovery`() {
        val tracker = PhysicalNetworkHandoverTracker<String>()
        tracker.reset("wifi")
        assertTrue(tracker.observe("cellular"))

        assertFalse(tracker.observe(null))
        assertFalse(tracker.hasPendingRecovery(null))
    }

    @Test
    fun `network loss waits for a replacement before reload`() {
        val tracker = PhysicalNetworkHandoverTracker<String>()
        tracker.reset("wifi")

        assertFalse(tracker.observe(null))
        assertTrue(tracker.observe("cellular"))
    }

    @Test
    fun `upstream arriving after VPN started offline reloads runtime`() {
        val tracker = PhysicalNetworkHandoverTracker<String>()
        tracker.reset(null)

        assertTrue(tracker.observe("wifi"))
    }

    @Test
    fun `cleared tracker ignores a late callback from old service lifecycle`() {
        val tracker = PhysicalNetworkHandoverTracker<String>()
        tracker.reset("wifi")
        tracker.clear()

        assertFalse(tracker.observe("cellular"))
    }

    // Signal lost and back on the same network: Android keeps the network object and, behind a carrier NAT, even the
    // address, while the connections to the server died with the path. Only airplane mode used to bring them back.
    @Test
    fun `the same network regaining internet reloads runtime once`() {
        val tracker = PhysicalNetworkHandoverTracker<String>()
        tracker.reset("cellular", link = "rmnet0|0a000001", validated = true)

        assertFalse(tracker.observe("cellular", link = "rmnet0|0a000001", validated = false))
        assertTrue(tracker.observe("cellular", link = "rmnet0|0a000001", validated = true))
        tracker.acknowledgeRecovery("cellular")
        assertFalse(tracker.observe("cellular", link = "rmnet0|0a000001", validated = true))
    }

    @Test
    fun `a network that was never seen without internet does not reload`() {
        val tracker = PhysicalNetworkHandoverTracker<String>()
        tracker.reset("wifi", validated = null)

        assertFalse(tracker.observe("wifi", validated = true))
        assertFalse(tracker.observe("wifi", validated = null))
    }

    // A recovery that failed (the kill switch then holds the tunnel without a core) is tried again on the same
    // network; before, only another network change retried it, so the phone stayed offline.
    @Test
    fun `a failed recovery is pending again on the same network`() {
        val tracker = PhysicalNetworkHandoverTracker<String>()
        tracker.reset("wifi")
        assertTrue(tracker.observe("cellular"))
        tracker.acknowledgeRecovery("cellular")

        tracker.retryRecovery("cellular")

        assertTrue(tracker.hasPendingRecovery("cellular"))
        tracker.retryRecovery("wifi")
        assertFalse(tracker.hasPendingRecovery("wifi"))
    }

    @Test
    fun `failed recoveries are retried sooner first and then every half minute`() {
        assertEquals(listOf(2_000L, 5_000L, 10_000L, 30_000L, 30_000L), (0..4).map(::handoverRetryDelayMillis))
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnAlwaysOnStartTest {

    @Test
    fun unflaggedServiceStartsAreReservedForSystemManagedAlwaysOnVpn() {
        assertTrue(isSystemManagedVpnStart(null))
        assertTrue(isSystemManagedVpnStart("android.net.VpnService"))
        assertFalse(isSystemManagedVpnStart(SkipiVpnServiceIntents.ACTION_START))
        assertFalse(isSystemManagedVpnStart(SkipiVpnServiceIntents.ACTION_STOP))
        assertFalse(isSystemManagedVpnStart(SkipiVpnServiceIntents.ACTION_EMERGENCY_STOP))
    }
}

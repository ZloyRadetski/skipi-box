// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.automation

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootBroadcastPolicyTest {
    @Test
    fun aBootOrAnAppUpdateMayConnect() {
        assertTrue(shouldHandleBootBroadcast(Intent.ACTION_BOOT_COMPLETED, vpnRunning = false))
        assertTrue(shouldHandleBootBroadcast(Intent.ACTION_MY_PACKAGE_REPLACED, vpnRunning = false))
    }

    @Test
    fun unprotectedQuickBootActionsAreIgnored() {
        assertFalse(shouldHandleBootBroadcast("android.intent.action.QUICKBOOT_POWERON", vpnRunning = false))
        assertFalse(shouldHandleBootBroadcast("com.htc.intent.action.QUICKBOOT_POWERON", vpnRunning = false))
        assertFalse(shouldHandleBootBroadcast(null, vpnRunning = false))
    }

    @Test
    fun aRunningTunnelIsNotRestarted() {
        assertFalse(shouldHandleBootBroadcast(Intent.ACTION_BOOT_COMPLETED, vpnRunning = true))
        assertFalse(shouldHandleBootBroadcast(Intent.ACTION_MY_PACKAGE_REPLACED, vpnRunning = true))
    }
}

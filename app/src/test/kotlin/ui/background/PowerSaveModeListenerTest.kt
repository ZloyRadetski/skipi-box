// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package ui.background

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.os.PowerManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Background animations rest as soon as power saving is switched on, not at the next settings change. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PowerSaveModeListenerTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager

    private fun switchPowerSave(on: Boolean) {
        shadowOf(power).setIsPowerSaveMode(on)
        context.sendBroadcast(Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun reportsTheCurrentModeAndEveryChangeUntilClosed() {
        shadowOf(power).setIsPowerSaveMode(false)
        val seen = mutableListOf<Boolean>()
        val listener = listenForPowerSaveMode(context) { seen += it }

        switchPowerSave(true)
        switchPowerSave(false)
        listener.close()
        switchPowerSave(true)

        assertEquals(listOf(false, true, false), seen)
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import features.multilink.MultilinkSettings
import features.multilink.MultilinkStatus
import features.multilink.MultilinkSync
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A Desktop window hidden to the tray still composes in the application scope, where waiting for a frame does not
 * suspend: only an explicit visibility stops the once-a-second status read there.
 */
class MultilinkStatusVisibilityTest {
    private val applies = AtomicInteger()
    private val reads = AtomicInteger()
    private val sync = MultilinkSync(
        apply = { applies.incrementAndGet(); Result.success(Unit) },
        readStatus = { reads.incrementAndGet(); Result.success("{}") },
    )

    private var visible by mutableStateOf(false)
    private var refresh by mutableStateOf(0)
    private var settings by mutableStateOf(MultilinkSettings(enabled = true))

    /** Renders all along, so frames are there to be had: nothing but [visible] may stop the reads. */
    private fun hosted(test: (draw: (millis: Long) -> Unit) -> Unit) {
        val scene = ImageComposeScene(width = 40, height = 40, density = Density(1f)).apply {
            setContent {
                val status: MultilinkStatus by rememberMultilinkStatus(
                    multilink = sync,
                    settings = settings,
                    tunnelRunning = true,
                    visible = visible,
                    refresh = refresh,
                    onError = {},
                )
                status.toString()
            }
        }
        try {
            var frame = 0L
            test { millis ->
                repeat((millis / 100).toInt()) {
                    scene.render(frame++ * 100_000_000L).close()
                    Thread.sleep(100)
                }
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun hiddenItAppliesTheSettingsAndReadsOnceInsteadOfPolling() = hosted { draw ->
        draw(3_000)
        assertEquals(1, applies.get())
        assertTrue(reads.get() in 1..2, "Core was asked ${reads.get()} times while hidden")

        val before = reads.get()
        settings = MultilinkSettings(enabled = true, excluded = listOf("wifi"))
        draw(2_500)
        assertEquals(2, applies.get(), "settings must keep being applied while hidden")
        assertEquals(before + 1, reads.get(), "one read follows an apply")
    }

    @Test
    fun aRefreshWhileHiddenReadsOnce() = hosted { draw ->
        draw(1_500)
        val before = reads.get()
        refresh++
        draw(2_500)
        assertEquals(before + 1, reads.get())
    }

    @Test
    fun theReadsReturnWithTheWindow() = hosted { draw ->
        draw(1_500)
        val before = reads.get()
        visible = true
        draw(2_600)
        assertTrue(reads.get() - before >= 3, "Core was asked only ${reads.get() - before} times on screen")
    }
}

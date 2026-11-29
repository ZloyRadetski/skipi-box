// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.diagnostics

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The DNS leak card asks for new frames only while a test runs; at rest it must let the window sleep. */
class DiagnosticsIdleAnimationTest {
    private fun model(headline: DnsLeakHeadline) = DnsLeakScreenModel(
        headline = headline,
        failureDetail = null,
        stage = null,
        exit = null,
        systemRows = emptyList(),
        publicRows = emptyList(),
        unanswered = emptyList(),
        leakCount = 0,
    )

    /** Renders three seconds of frames and says whether the scene still wants another one. */
    private fun wantsFramesAfterSettling(headline: DnsLeakHeadline): Boolean {
        val scene = ImageComposeScene(width = 480, height = 640, density = Density(1f))
        try {
            scene.setContent {
                ProvideSkipiTheme(colors = LocalAppColors.current) {
                    SkipiDnsLeakHero(model = model(headline), onStart = {}, onStop = {})
                }
            }
            for (frame in 0..180) {
                scene.render(frame * 16_666_667L).close()
            }
            return scene.hasInvalidations()
        } finally {
            scene.close()
        }
    }

    @Test
    fun theRingAnimatesWhileTheTestRuns() {
        assertTrue(wantsFramesAfterSettling(DnsLeakHeadline.Running))
    }

    @Test
    fun anIdleCardRequestsNoFrames() {
        assertFalse(wantsFramesAfterSettling(DnsLeakHeadline.Idle))
    }

    @Test
    fun aFinishedCardRequestsNoFrames() {
        assertFalse(wantsFramesAfterSettling(DnsLeakHeadline.NoLeak))
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.diagnostics

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import features.tools.ipinfo.IpInfoState
import kotlin.test.Test
import kotlin.test.assertEquals

/** The address may have changed since the last visit, so an earlier answer is not shown as the current one. */
class SkipiIpInfoScreenRefreshTest {
    private var state by mutableStateOf<IpInfoState>(IpInfoState.Idle)
    private var refreshes = 0

    private fun withScreen(check: (render: () -> Unit) -> Unit) {
        val scene = ImageComposeScene(width = 480, height = 640, density = Density(1f))
        var frame = 0
        val render = { repeat(5) { scene.render(frame++ * 16_666_667L).close() } }
        try {
            scene.setContent {
                ProvideSkipiTheme(colors = LocalAppColors.current) {
                    SkipiIpInfoScreen(
                        state = state,
                        padding = PaddingValues(),
                        isWideScreen = false,
                        onBack = {},
                        onRefresh = { refreshes++; state = IpInfoState.Loading },
                        onCopy = { _, _ -> },
                    )
                }
            }
            render()
            check(render)
        } finally {
            scene.close()
        }
    }

    @Test
    fun openingTheScreenAsksAgainInsteadOfShowingAnEarlierAnswer() {
        state = IpInfoState.Failure(errorMessage = "earlier", isTunnelIssue = false)
        withScreen { assertEquals(1, refreshes) }
    }

    @Test
    fun openingTheScreenDoesNotRestartALookupInProgress() {
        state = IpInfoState.Loading
        withScreen { assertEquals(0, refreshes) }
    }

    @Test
    fun aTunnelChangeWhileTheScreenIsOpenAsksAgain() = withScreen { render ->
        assertEquals(1, refreshes)
        state = IpInfoState.Failure(errorMessage = null, isTunnelIssue = false)
        render()
        assertEquals(1, refreshes)

        state = IpInfoState.Idle
        render()

        assertEquals(2, refreshes)
    }
}

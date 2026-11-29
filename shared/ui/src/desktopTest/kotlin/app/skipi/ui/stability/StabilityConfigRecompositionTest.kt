// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.stability

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import app.skipi.app.home.ProxyHomeButtonPosition
import features.config.RoutingTableRow
import features.config.TrafficConfigState
import features.logs.CoreLogEntry
import features.multilink.MultilinkLink
import features.multilink.MultilinkOverview
import features.multilink.MultilinkPhase
import features.multilink.MultilinkSettings
import features.multilink.MultilinkShare
import features.multilink.MultilinkStatus
import features.tools.speedtest.SpeedTestResult
import features.tools.speedtest.SpeedTestState
import platform.TunnelFailure
import platform.TunnelSnapshot
import platform.TunnelTraffic
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/**
 * The immutable models of :shared:core and :shared:app that screens take as parameters: a new but equal instance must
 * not recompose the composable that shows it. The Compose compiler only knows that from compose-stability.conf.
 */
@OptIn(ExperimentalTestApi::class)
class StabilityConfigRecompositionTest {
    /** Shows one instance, then an equal copy of it, and checks that the receiving composable ran only once. */
    private fun <T : Any> assertAnEqualCopyIsSkipped(
        first: T,
        copy: T,
        probe: @Composable (T, IntArray) -> Unit,
    ) = runComposeUiTest {
        assertEquals(first, copy)
        assertNotSame(first, copy)
        var step by mutableIntStateOf(0)
        val hostRuns = IntArray(1)
        val probeRuns = IntArray(1)
        setContent {
            val value = if (step == 0) first else copy
            SideEffect { hostRuns[0]++ }
            probe(value, probeRuns)
        }
        waitForIdle()

        step = 1
        waitForIdle()

        assertTrue(hostRuns[0] >= 2, "the host must have recomposed")
        assertEquals(1, probeRuns[0], "${first::class.simpleName} recomposed for an equal instance")
    }

    @Test
    fun multilinkStatus() {
        val value = MultilinkStatus(enabled = true)
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowMultilinkStatus(shown, runs) }
    }

    @Test
    fun multilinkSettings() {
        val value = MultilinkSettings(enabled = true)
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowMultilinkSettings(shown, runs) }
    }

    @Test
    fun multilinkLink() {
        val value = MultilinkLink(id = "eth0", name = "Ethernet")
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowMultilinkLink(shown, runs) }
    }

    @Test
    fun multilinkOverview() {
        val value = MultilinkOverview(MultilinkPhase.Off)
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowMultilinkOverview(shown, runs) }
    }

    @Test
    fun multilinkShare() {
        val value = MultilinkShare("eth0", 0.5)
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowMultilinkShare(shown, runs) }
    }

    @Test
    fun floatingButtonPosition() {
        val value = ProxyHomeButtonPosition(1f, 1f)
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowButtonPosition(shown, runs) }
    }

    @Test
    fun tunnelSnapshot() {
        val value = TunnelSnapshot()
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowTunnelSnapshot(shown, runs) }
    }

    @Test
    fun tunnelTraffic() {
        val value = TunnelTraffic(uploadBytes = 1, downloadBytes = 2)
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowTunnelTraffic(shown, runs) }
    }

    @Test
    fun tunnelFailure() {
        val value = TunnelFailure(code = "example", message = "Example", recoverable = true)
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowTunnelFailure(shown, runs) }
    }

    @Test
    fun trafficConfigState() {
        val value = TrafficConfigState(id = 1, name = "Example", rawConfig = "")
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowTrafficConfigState(shown, runs) }
    }

    @Test
    fun routingTableRow() {
        val value = RoutingTableRow(name = "Example")
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowRoutingTableRow(shown, runs) }
    }

    @Test
    fun coreLogEntry() {
        val value = CoreLogEntry(id = 1, time = "00:00:00", level = "info", message = "Example")
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowCoreLogEntry(shown, runs) }
    }

    @Test
    fun speedTestState() {
        val value = SpeedTestState()
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowSpeedTestState(shown, runs) }
    }

    @Test
    fun speedTestResult() {
        val value = SpeedTestResult(pingMs = 1.0, jitterMs = 1.0, downloadMbps = 1.0, uploadMbps = 1.0)
        assertAnEqualCopyIsSkipped(value, value.copy()) { shown, runs -> ShowSpeedTestResult(shown, runs) }
    }
}

// One composable per model: the compiler decides about skipping from the declared parameter type.

private fun IntArray.ran(value: Any) {
    check(value.hashCode() == value.hashCode())
    this[0]++
}

@Composable
private fun ShowMultilinkStatus(value: MultilinkStatus, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowMultilinkSettings(value: MultilinkSettings, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowMultilinkLink(value: MultilinkLink, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowMultilinkOverview(value: MultilinkOverview, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowMultilinkShare(value: MultilinkShare, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowButtonPosition(value: ProxyHomeButtonPosition, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowTunnelSnapshot(value: TunnelSnapshot, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowTunnelTraffic(value: TunnelTraffic, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowTunnelFailure(value: TunnelFailure, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowTrafficConfigState(value: TrafficConfigState, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowRoutingTableRow(value: RoutingTableRow, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowCoreLogEntry(value: CoreLogEntry, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowSpeedTestState(value: SpeedTestState, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

@Composable
private fun ShowSpeedTestResult(value: SpeedTestResult, runs: IntArray) {
    SideEffect { runs.ran(value) }
}

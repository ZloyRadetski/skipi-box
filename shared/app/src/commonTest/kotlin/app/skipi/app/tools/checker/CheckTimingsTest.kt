// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import features.tools.reachability.ProbeResult
import features.tools.reachability.ProbeStage
import kotlin.test.Test
import kotlin.test.assertEquals

class CheckTimingsTest {
    @Test
    fun theSummaryGivesTheTotalTheSlowestPerPathAndTheSlowestProbes() {
        val timings = listOf(
            ProbeTiming("ya.ru", ProbePath.Direct, ProbeResult.Answered(302, "", 120), 130),
            ProbeTiming("instagram.com", ProbePath.Direct, ProbeResult.Failed(ProbeStage.Timeout), 5_003),
            ProbeTiming("x.com", ProbePath.Direct, ProbeResult.Failed(ProbeStage.Tls), 4_100),
            ProbeTiming("YouTube", ProbePath.Tunnel, ProbeResult.Answered(200, "", 540), 560),
            ProbeTiming("1.2.3.4:443", ProbePath.Tunnel, ProbeResult.Connected(40), 45),
        )

        assertEquals(
            "Check took 5210 ms, 5 probes; slowest direct 5003 ms, tunnel 560 ms; " +
                "slowest: instagram.com direct 5003 ms Timeout, x.com direct 4100 ms Tls, YouTube tunnel 560 ms 200",
            checkTimingsSummary(totalMillis = 5_210, timings = timings, slowest = 3),
        )
    }

    @Test
    fun aCheckWithoutATunnelNamesOnlyTheDirectPath() {
        val timings = listOf(ProbeTiming("ya.ru", ProbePath.Direct, ProbeResult.Connected(10), 12))

        assertEquals(
            "Check took 20 ms, 1 probes; slowest direct 12 ms; slowest: ya.ru direct 12 ms connected",
            checkTimingsSummary(totalMillis = 20, timings = timings),
        )
    }
}

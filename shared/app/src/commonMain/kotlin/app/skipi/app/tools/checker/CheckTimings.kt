// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import features.tools.reachability.ProbeResult

/** How long one probe of a check took: [name] is the site's address or the service's name. */
data class ProbeTiming(val name: String, val path: ProbePath, val result: ProbeResult, val millis: Long)

/** One log line on where a check spent its time: the total, the slowest probe of each path, and the slowest probes. */
fun checkTimingsSummary(totalMillis: Long, timings: List<ProbeTiming>, slowest: Int = 5): String {
    val perPath = ProbePath.entries.mapNotNull { path ->
        timings.filter { it.path == path }.maxOfOrNull { it.millis }?.let { "${path.label()} $it ms" }
    }
    val worst = timings.sortedByDescending { it.millis }.take(slowest).joinToString(", ") { timing ->
        "${timing.name} ${timing.path.label()} ${timing.millis} ms ${timing.result.label()}"
    }
    return "Check took $totalMillis ms, ${timings.size} probes; slowest ${perPath.joinToString(", ")}; slowest: $worst"
}

private fun ProbePath.label(): String = name.lowercase()

private fun ProbeResult.label(): String = when (this) {
    is ProbeResult.Answered -> status.toString()
    is ProbeResult.Connected -> "connected"
    is ProbeResult.Failed -> stage.name
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.diagnostics

/** The marks of the dial. They are spread evenly, so the low speeds that matter most get the room. */
internal val SpeedGaugeMarks = listOf(0, 5, 10, 50, 100, 250, 500, 750, 1000)

/** Where [mbps] sits on the dial, 0f at the first mark and 1f at the last; beyond the scale it stays at 1f. */
internal fun speedGaugeFraction(mbps: Double): Float {
    if (mbps <= 0.0) return 0f
    val last = SpeedGaugeMarks.lastIndex
    if (mbps >= SpeedGaugeMarks[last]) return 1f
    val upper = SpeedGaugeMarks.indexOfFirst { mark -> mark > mbps }
    val lower = upper - 1
    val within = (mbps - SpeedGaugeMarks[lower]) / (SpeedGaugeMarks[upper] - SpeedGaugeMarks[lower])
    return ((lower + within) / last).toFloat()
}

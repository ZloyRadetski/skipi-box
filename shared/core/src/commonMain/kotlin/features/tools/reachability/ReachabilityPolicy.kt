// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools.reachability

/** Platform-neutral reading of probe results. */
object ReachabilityPolicy {
    /** "Unavailable for legal reasons". */
    private const val RegionLockStatus = 451

    /** Text of the pages that check for a browser instead of answering. */
    private val BotCheckMarks = listOf("Just a moment", "challenge-platform", "cf-chl", "cf_chl")

    private fun isBotCheck(body: String) = BotCheckMarks.any { body.contains(it, ignoreCase = true) }

    fun verdict(local: GroupScore, foreign: GroupScore, blocked: GroupScore): NetworkVerdict = when {
        !local.isOpen && !foreign.isOpen -> NetworkVerdict.NoInternet
        !local.isOpen -> NetworkVerdict.Unclear
        !foreign.isOpen -> NetworkVerdict.Whitelist
        blocked.total > 0 && !blocked.isOpen -> NetworkVerdict.Blacklist
        else -> NetworkVerdict.Open
    }

    fun serviceStatus(service: CheckerService, result: ProbeResult): ServiceStatus = when (result) {
        is ProbeResult.Failed -> ServiceStatus.Unreachable
        is ProbeResult.Connected -> ServiceStatus.Available
        // A refusal is a region lock only when it says so: Cloudflare and the like answer a script with 403, 429 or
        // 503 where a browser gets through, so such an answer means the service was reached.
        is ProbeResult.Answered -> when {
            result.status == RegionLockStatus -> ServiceStatus.RegionLocked
            service.unavailableMarkers.any { result.body.contains(it, ignoreCase = true) } -> ServiceStatus.RegionLocked
            result.status >= 500 && !isBotCheck(result.body) -> ServiceStatus.Unreachable
            else -> ServiceStatus.Available
        }
    }

    /** A site that answers anything at all is not blocked: the block shows as a failure to connect or to shake hands. */
    fun reached(result: ProbeResult): Boolean = result !is ProbeResult.Failed
}

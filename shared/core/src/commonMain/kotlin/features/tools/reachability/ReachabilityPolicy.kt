// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools.reachability

/** Platform-neutral reading of probe results. */
object ReachabilityPolicy {
    /** HTTP answers a service gives a region it refuses. */
    private val RegionLockStatuses = setOf(403, 451)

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
        is ProbeResult.Answered -> when {
            result.status in RegionLockStatuses -> ServiceStatus.RegionLocked
            service.unavailableMarkers.any { result.body.contains(it, ignoreCase = true) } -> ServiceStatus.RegionLocked
            result.status >= 400 -> ServiceStatus.Unreachable
            else -> ServiceStatus.Available
        }
    }

    /** A site that answers anything at all is not blocked: the block shows as a failure to connect or to shake hands. */
    fun reached(result: ProbeResult): Boolean = result !is ProbeResult.Failed
}

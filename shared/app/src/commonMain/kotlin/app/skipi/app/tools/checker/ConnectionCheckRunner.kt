// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import features.tools.reachability.CheckAddress
import features.tools.reachability.CheckerCountry
import features.tools.reachability.CheckerService
import features.tools.reachability.CheckerSettings
import features.tools.reachability.ControlGroup
import features.tools.reachability.CountryList
import features.tools.reachability.GroupScore
import features.tools.reachability.NetworkVerdict
import features.tools.reachability.ProbeResult
import features.tools.reachability.ReachabilityPolicy
import features.tools.reachability.ServiceList
import features.tools.reachability.ServiceStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** How the host reaches an address: around the tunnel, as the network itself sees it, or through it. */
enum class ProbePath { Direct, Tunnel }

/**
 * Host-owned probe of one address. The host must keep [ProbePath.Direct] off the tunnel and [ProbePath.Tunnel] on it,
 * and never fall back from one to the other.
 */
fun interface ReachabilityProbe {
    suspend fun probe(address: CheckAddress, path: ProbePath): ProbeResult
}

/** One site to check: a control site of the country ([group] set) or an address of the user's own. */
data class CheckSite(val address: String, val group: ControlGroup?, val target: CheckAddress)

/** Everything one check of the current connection asks, built from the lists and the user's settings. */
data class ConnectionCheckPlan(
    val country: CheckerCountry,
    val sites: List<CheckSite>,
    val services: List<CheckerService>,
    val tunnel: Boolean,
) {
    /** Sites are asked directly, and through the tunnel as well when there is one; services only once. */
    val probeCount: Int get() = sites.size * (if (tunnel) 2 else 1) + services.size

    companion object {
        fun of(country: CountryList, services: ServiceList, settings: CheckerSettings, tunnel: Boolean): ConnectionCheckPlan {
            val listed = ControlGroup.entries.flatMap { group ->
                country.sites(group).filter(settings::isEnabled).mapNotNull { address ->
                    CheckAddress.parse(address)?.let { CheckSite(address, group, it) }
                }
            }
            val own = settings.custom.filter(settings::isEnabled).mapNotNull { key ->
                CheckAddress.parse(key)?.let { CheckSite(key, null, it) }
            }
            return ConnectionCheckPlan(
                country = country.country,
                sites = listed + own,
                services = services.services.filter { settings.isEnabled(it.id) },
                tunnel = tunnel,
            )
        }
    }
}

data class SiteCheck(
    val address: String,
    val group: ControlGroup?,
    val direct: ProbeResult,
    /** Null when there was no tunnel to check through. */
    val tunnel: ProbeResult?,
)

data class ServiceCheck(val service: CheckerService, val status: ServiceStatus, val result: ProbeResult)

data class ConnectionReport(
    val country: CheckerCountry,
    val verdict: NetworkVerdict,
    val scores: Map<ControlGroup, GroupScore>,
    /** Checked through the tunnel, or directly when there was none. */
    val services: List<ServiceCheck>,
    val sites: List<SiteCheck>,
    val tunnel: Boolean,
)

/** Checks the current connection: the verdict from the direct path, the services over the path apps take. */
class ConnectionCheckRunner(
    private val probe: ReachabilityProbe,
    private val parallelism: Int = 8,
) {
    suspend fun run(plan: ConnectionCheckPlan, onProgress: (done: Int, total: Int) -> Unit): ConnectionReport = coroutineScope {
        val permits = Semaphore(parallelism)
        val counter = Mutex()
        var done = 0
        suspend fun ask(address: CheckAddress, path: ProbePath): ProbeResult {
            val result = permits.withPermit { probe.probe(address, path) }
            counter.withLock { onProgress(++done, plan.probeCount) }
            return result
        }

        val servicePath = if (plan.tunnel) ProbePath.Tunnel else ProbePath.Direct
        val services = plan.services.map { service ->
            async {
                val target = CheckAddress.parse(service.url) ?: CheckAddress.Web(service.url)
                val result = ask(target, servicePath)
                ServiceCheck(service, ReachabilityPolicy.serviceStatus(service, result), result)
            }
        }
        val sites = plan.sites.map { site ->
            async {
                val direct = async { ask(site.target, ProbePath.Direct) }
                val tunnel = if (plan.tunnel) async { ask(site.target, ProbePath.Tunnel) } else null
                SiteCheck(site.address, site.group, direct.await(), tunnel?.await())
            }
        }.awaitAll()

        val scores = ControlGroup.entries.associateWith { group ->
            val ofGroup = sites.filter { it.group == group }
            GroupScore(ofGroup.count { ReachabilityPolicy.reached(it.direct) }, ofGroup.size)
        }
        ConnectionReport(
            country = plan.country,
            verdict = ReachabilityPolicy.verdict(
                scores.getValue(ControlGroup.Local),
                scores.getValue(ControlGroup.Foreign),
                scores.getValue(ControlGroup.Blocked),
            ),
            scores = scores,
            services = services.awaitAll(),
            sites = sites,
            tunnel = plan.tunnel,
        )
    }
}

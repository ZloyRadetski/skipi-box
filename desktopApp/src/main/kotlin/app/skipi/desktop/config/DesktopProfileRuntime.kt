// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.model.RoutingConfigRecord
import engine.xray.XrayResourceRoutingRuleValidator
import engine.xray.XraySniffingOptions
import features.config.TrafficConfigAndroidSettings
import features.config.TrafficConfigDnsInputs
import features.config.TrafficConfigReference
import features.config.TrafficConfigServerTarget
import features.config.TrafficConfigRuntimePlan
import features.config.TrafficConfigRuntimePlanInput
import features.config.TrafficConfigRuntimePlanner
import features.config.TrafficConfigState
import features.config.withSkipiSettingsReadFromRawConfig

/**
 * What the active profile decides for a start, read the way Android's `withActiveTrafficConfigApplied`
 * reads it: the profile owns IPv6, DNS, hosts, sniffing, Mux, Fragment and the TUN DNS, so none of
 * them is a global Desktop setting while a profile is active.
 */
internal class DesktopProfileRuntime(
    val settings: TrafficConfigAndroidSettings,
    val plan: TrafficConfigRuntimePlan,
)

internal fun planDesktopProfileRuntime(
    profile: DesktopStoredConfig,
    configs: List<DesktopStoredConfig>,
    /** The servers a policy may name by remarks; their outbound tag is their id, as on Android. */
    servers: List<DesktopStoredProxyServer> = emptyList(),
): DesktopProfileRuntime {
    val settings = TrafficConfigState(id = profile.id, name = profile.name, rawConfig = profile.content)
        .withSkipiSettingsReadFromRawConfig()
        .androidSettings
    val defaults = DesktopDnsInputs()
    val plan = TrafficConfigRuntimePlanner.plan(
        TrafficConfigRuntimePlanInput(
            rawConfig = profile.content,
            configs = configs.map { config -> TrafficConfigReference(config.id, config.content) },
            servers = servers.mapNotNull { stored ->
                stored.decode().getOrNull()?.let { server ->
                    TrafficConfigServerTarget(remarks = server.getInfo().remarks, outboundTag = stored.id.toString())
                }
            },
            enableIpv6Fallback = false,
            enableIpv6PreferFallback = false,
            dnsInputs = TrafficConfigDnsInputs(
                profileProxyDns = settings.proxyDns,
                profileDirectDns = settings.directDns,
                profileDirectDnsDomains = settings.directDnsDomains,
                profileDnsHosts = settings.dnsHosts,
                existingProxyDns = defaults.proxyDns,
                existingDirectDns = defaults.directDns,
                existingDirectDnsDomains = defaults.directDnsDomains,
                existingDnsHosts = defaults.dnsHosts,
            ),
        ),
    )
    return DesktopProfileRuntime(settings, plan)
}

/** The runtime of the selected profile; null when no profile is selected. */
internal fun DesktopConfigLibrary.activeProfileRuntime(servers: List<DesktopStoredProxyServer> = emptyList()): DesktopProfileRuntime? =
    activeProfile?.let { profile -> planDesktopProfileRuntime(profile, configs, servers) }

internal fun DesktopProfileRuntime.toDnsInputs(): DesktopDnsInputs = DesktopDnsInputs(
    proxyDns = plan.proxyDns,
    directDns = plan.directDns,
    directDnsDomains = plan.directDnsDomains,
    dnsHosts = plan.dnsHosts,
    enableIpv6 = plan.enableIpv6,
    enableIpv6Prefer = plan.enableIpv6Prefer,
    tunDns = settings.tunVpnDns,
    enableFakeDns = settings.enableFakeDns,
    fakeDnsIpPool = settings.fakeDnsIpPool,
    fakeDnsPoolSize = settings.fakeDnsPoolSize,
)

/** Android's TUN DNS: the active profile's value replaces the global one, even when the profile leaves it at the default. */
internal fun DesktopProfileRuntime?.tunVpnDnsOr(globalTunVpnDns: String): String =
    this?.settings?.tunVpnDns ?: globalTunVpnDns

/** The listener's sniffing; it restores the names behind FakeDNS addresses whenever FakeDNS is on. */
internal fun DesktopProfileRuntime.sniffingOptions(answerTunDns: Boolean) = XraySniffingOptions(
    enabled = settings.enableSniffing,
    routeOnly = settings.enableSniffingRouteOnly,
    enableFakeDns = settings.enableFakeDns && answerTunDns,
)

/** The profile's rules, final policy and domain strategy as the routing record the shared planner reads. */
internal fun DesktopProfileRuntime.toRoutingRecord(): RoutingConfigRecord = RoutingConfigRecord(
    domainStrategy = settings.routeDomainStrategy,
    defaultOutboundTag = plan.defaultRouteOutboundTag,
    rules = plan.routeRules,
)

/**
 * Desktop's resource policy for routing rules. Values the bundled geo files cannot serve (`geoip:asNNN`, an
 * `ext:` file Desktop does not ship) are reported as unapplied instead of failing the connect.
 */
internal fun desktopRoutingRuleValidator(
    hasResourceTag: ((fileName: String, tag: String, originalRule: String) -> Boolean)? = null,
): XrayResourceRoutingRuleValidator = XrayResourceRoutingRuleValidator(
    hasResourceTag = hasResourceTag,
    canServe = { rule ->
        val value = rule.trim()
        when {
            AsnGeoIpRule.matches(value) -> false
            value.startsWith("ext:", ignoreCase = true) && hasResourceTag == null -> {
                val file = value.substringAfter(':').substringBefore(':').trim().removeSuffix(".dat").lowercase()
                file == "geoip" || file == "geosite"
            }
            else -> true
        }
    },
)

private val AsnGeoIpRule = Regex("""geoip:as\d+""", RegexOption.IGNORE_CASE)

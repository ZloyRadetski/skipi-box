// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import engine.vpn.VpnDefaults
import engine.xray.DefaultDirectDnsDomains
import engine.xray.XrayDnsPlan
import engine.xray.XrayDnsPlanRequest
import engine.xray.XrayFakeDnsIpv4OnlyPoolSize
import engine.xray.XrayFakeDnsIpv4Pool
import engine.xray.XrayRoutingRuleValidator
import engine.xray.planXrayDns

/** Global DNS values used when no profile supplies them; Android has no setter for them either. */
internal data class DesktopDnsInputs(
    val proxyDns: List<String> = VpnDefaults.PROXY_DNS_SERVERS,
    val directDns: List<String> = VpnDefaults.DIRECT_DNS_SERVERS,
    val directDnsDomains: List<String> = DefaultDirectDnsDomains,
    val dnsHosts: List<String> = emptyList(),
    val enableIpv6: Boolean = false,
    val enableIpv6Prefer: Boolean = false,
    /** Android's TUN DNS: the resolver the plan falls back to when no proxy DNS is configured. */
    val tunDns: String = VpnDefaults.IPV4_DNS,
    val enableFakeDns: Boolean = false,
    val fakeDnsIpPool: String = XrayFakeDnsIpv4Pool,
    val fakeDnsPoolSize: Int = XrayFakeDnsIpv4OnlyPoolSize,
)

/**
 * Builds Android's DNS plan. As on Android, FakeDNS works only together with the local DNS, which on
 * Desktop means Core answering the TUN's queries ([answerTunDns]).
 */
internal fun planDesktopXrayDns(
    inputs: DesktopDnsInputs,
    startupProxyServerDomains: List<String>,
    ruleValidator: XrayRoutingRuleValidator,
    answerTunDns: Boolean,
): XrayDnsPlan = planXrayDns(
    XrayDnsPlanRequest(
        proxyDnsServers = inputs.proxyDns,
        directDnsServers = inputs.directDns,
        appDirectDnsServers = inputs.directDns,
        defaultDirectDnsServers = VpnDefaults.DIRECT_DNS_SERVERS,
        directDnsDomains = ruleValidator.filterValidDomainRules(inputs.directDnsDomains),
        dnsHosts = inputs.dnsHosts,
        startupProxyServerDomains = startupProxyServerDomains,
        enableIpv6 = inputs.enableIpv6,
        enableFakeDns = inputs.enableFakeDns && answerTunDns,
        fakeDnsIpPool = inputs.fakeDnsIpPool,
        fakeDnsPoolSize = inputs.fakeDnsPoolSize,
        tunDns = inputs.tunDns,
        fallbackDnsServer = VpnDefaults.IPV4_DNS,
    ),
)

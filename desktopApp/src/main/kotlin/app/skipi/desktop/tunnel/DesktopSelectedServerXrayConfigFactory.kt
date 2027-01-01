// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import engine.xray.XrayRouteTarget
import engine.xray.XrayRouteTargetKind
import engine.xray.fileSystemXrayResourceTagLookup
import engine.xray.hasXrayResourceFile
import engine.xray.startupProxyServerDnsDomains
import app.skipi.app.model.RoutingConfigRecord
import app.skipi.app.proxy.ProxyServerRow
import app.skipi.app.proxy.XrayOutboundPlanner
import app.skipi.app.proxy.XrayOutboundPlanningInput
import engine.xray.XrayFragmentOutboundOptions
import engine.xray.XrayMuxOutboundOptions
import engine.xray.XrayOutboundTransportOptions
import engine.xray.startupProxyServerHostDnsDomains
import engine.xray.xrayDirectOutboundDomainStrategy
import engine.xray.xrayWireguardDomainStrategy
import engine.xray.XrayGeneratedConfigInput
import engine.xray.buildGeneratedXrayConfig
import features.proxy.server.model.serverHost
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import platform.buildLogJson
import engine.xray.XrayTags
import engine.xray.validateXrayExternalDomainResources
import engine.vpn.VpnDefaults
import engine.vpn.planAmneziaWgBridge
import engine.vpn.withAmneziaWgBridge
import features.proxy.server.model.AmneziaWg
import features.proxy.server.model.Custom
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.stripLeadingCountryFlag
import platform.LocalProxyXrayConfigFactory
import platform.LocalProxyXrayConfigOptions
import java.nio.file.Path
import engine.xray.dnsDialerProxyTag

/** Builds a local listener config from the selected row and Android's shared proxy planner. */
object DesktopSelectedServerXrayConfigFactory {
    fun build(
        serverLibrary: DesktopServerLibrary,
        routing: RoutingConfigRecord,
        trafficConfigContentById: Map<Int, String>,
        options: LocalProxyXrayConfigOptions,
        subscriptionPingUrl: String,
        latencyByServerId: Map<Int, DesktopServerLatencyResult>,
        routingDataDirectory: Path? = null,
    ): Result<String>? = buildGenerated(
        serverLibrary = serverLibrary,
        routing = routing,
        trafficConfigContentById = trafficConfigContentById,
        options = options,
        subscriptionPingUrl = subscriptionPingUrl,
        latencyByServerId = latencyByServerId,
        routingDataDirectory = routingDataDirectory,
    )?.map { generated -> generated.json }

    /** Builds the configuration and the AmneziaWG runner it needs started before Core, if any. */
    internal fun buildGenerated(
        serverLibrary: DesktopServerLibrary,
        routing: RoutingConfigRecord,
        trafficConfigContentById: Map<Int, String>,
        options: LocalProxyXrayConfigOptions,
        subscriptionPingUrl: String,
        latencyByServerId: Map<Int, DesktopServerLatencyResult>,
        routingDataDirectory: Path? = null,
        amneziaWgDnsServers: List<String> = listOf(VpnDefaults.IPV4_DNS),
        tunVpnDns: String = VpnDefaults.IPV4_DNS,
        /** TUN mode: Core's DNS answers port 53 on the SOCKS inbound, see [buildDesktopSelectedServerConfigWithBridge]. */
        answerTunDns: Boolean = false,
        /**
         * The active Shadowrocket profile. Its groups, DNS, IPv6, sniffing, Mux and Fragment replace the
         * global ones, as Android's `withActiveTrafficConfigApplied`; [routing] then is the profile's own routing.
         */
        profile: DesktopProfileRuntime? = null,
    ): Result<DesktopGeneratedXrayConfig>? {
        val selectedId = serverLibrary.selectedServerId ?: return null
        val selectedStored = serverLibrary.servers.firstOrNull { stored -> stored.id == selectedId } ?: return null
        return selectedStored.decode().mapCatching { selectedServer ->
            LocalProxyXrayConfigFactory.validateOptions(options)
            validateServer(selectedServer)
            if (selectedServer is Custom) {
                val raw = buildDesktopCustomXrayConfigResult(
                        selectedServer,
                        options,
                        answerTunDns = answerTunDns,
                        skipiRouting = customServerSkipiRouting(
                            profile = null,
                            routing = routing,
                            rawRoutePlanning = DesktopRawRoutePlanning(
                                serverLibrary, trafficConfigContentById, subscriptionPingUrl, latencyByServerId,
                            ),
                        ),
                )
                return@mapCatching DesktopGeneratedXrayConfig(raw.json, unappliedRules = raw.unappliedRules)
            }
            // A profile's external rule-sets are skipped and reported when the file is missing, never an error.
            routingDataDirectory?.takeIf { profile == null }?.let { dataDirectory ->
                validateXrayExternalDomainResources(routing.rules) { fileName ->
                    hasXrayResourceFile(dataDirectory.toFile(), fileName)
                }
            }

            val hasResourceTag = routingDataDirectory?.let { dataDirectory ->
                fileSystemXrayResourceTagLookup(dataDirectory.toFile())
            }

            val records = serverLibrary.servers.mapNotNull { stored ->
                val server = if (stored === selectedStored) {
                    selectedServer
                } else {
                    stored.decode().getOrNull()
                } ?: return@mapNotNull null
                ProxyServerRow(
                    id = stored.id,
                    groupId = stored.subscriptionId ?: DesktopProxyGroupIds.DefaultManualSubscriptionId,
                    server = server,
                    latency = latencyByServerId[stored.id].toPlannerLatency(),
                )
            }
            val selectedRecord = records.first { record -> record.id == selectedId }
            val rawPlan = XrayOutboundPlanner.plan(
                XrayOutboundPlanningInput(
                    selectedServer = selectedRecord,
                    servers = records,
                    routeRules = routing.rules,
                    defaultRouteOutboundTag = routing.defaultOutboundTag,
                    shadowrocketPolicyGroups = profile?.plan?.policyGroups.orEmpty(),
                    trafficConfigContentById = trafficConfigContentById,
                    enableLocalDns = answerTunDns,
                    enableFragment = profile?.settings?.enableFragment == true,
                    subscriptionPingUrl = subscriptionPingUrl,
                    stripLeadingFlag = { value -> value.stripLeadingCountryFlag() },
                    isUsableMember = { server -> server.validateFull().isEmpty() },
                ),
            )
            if (rawPlan.skippedMemberIds.isNotEmpty()) {
                DesktopLogger.warn("XrayConfig", "Balancer members left out, they cannot run: ${rawPlan.skippedMemberIds.joinToString()}")
            }
            // AmneziaWG runs in Core's native runner; Xray reaches it through a loopback SOCKS outbound.
            val amneziaWgPlan = planAmneziaWgBridge(
                servers = rawPlan.proxyOutbounds.mapNotNull { it.server as? AmneziaWg },
                dnsServers = amneziaWgDnsServers,
                reservedPorts = options.reservedLocalPorts(),
            )
            val plan = amneziaWgPlan?.let(rawPlan::withAmneziaWgBridge) ?: rawPlan
            val ruleValidator = desktopRoutingRuleValidator(hasResourceTag)
            val dnsInputs = profile?.toDnsInputs() ?: DesktopDnsInputs(tunDns = tunVpnDns)
            val dnsPlan = planDesktopXrayDns(
                inputs = dnsInputs,
                // Every server in the list, not only the connected one: a ping asks this DNS for their addresses, and
                // the proxy DNS would give the ones meant for the tunnel's exit.
                startupProxyServerDomains = (
                    plan.proxyOutbounds.startupProxyServerDnsDomains() +
                        records.map { record -> record.server.serverHost() }.startupProxyServerHostDnsDomains()
                    ).distinct(),
                ruleValidator = ruleValidator,
                answerTunDns = answerTunDns,
            )
            plan.proxyOutbounds.forEach { outbound -> outbound.server?.let(::validateServer) }

            val settings = profile?.settings
            val muxOptions = settings?.takeIf { it.enableMux }?.let {
                XrayMuxOutboundOptions(it.muxConcurrency, it.muxXudpConcurrency, it.muxXudpProxyUdp443)
            }
            val fragmentOptions = settings?.takeIf { it.enableFragment }?.let {
                XrayFragmentOutboundOptions(
                    domainStrategy = xrayDirectOutboundDomainStrategy(dnsInputs.enableIpv6, dnsInputs.enableIpv6Prefer),
                    packets = it.fragmentPackets,
                    length = it.fragmentLength,
                    interval = it.fragmentInterval,
                )
            }
            val effectiveOptions = if (profile == null) options else options.copy(sniffing = profile.sniffingOptions(answerTunDns), mux = null, fragment = null)
            val generated = buildGeneratedXrayConfig(
                XrayGeneratedConfigInput(
                    outboundPlan = plan,
                    dnsPlan = dnsPlan,
                    log = effectiveOptions.buildLogJson(),
                    inbounds = LocalProxyXrayConfigFactory.buildInbounds(effectiveOptions),
                    routeDomainStrategy = routing.domainStrategy,
                    routeRules = routing.rules,
                    defaultRouteOutboundTag = routing.defaultOutboundTag,
                    routeTargets = plan.routeTargets +
                        (XrayTags.DIRECT to XrayRouteTarget(XrayTags.DIRECT, XrayRouteTargetKind.Outbound)),
                    enableLocalDns = answerTunDns,
                    dnsHijackInboundTags = desktopTunDnsHijackInboundTags(answerTunDns),
                    ruleValidator = ruleValidator,
                    // Like Android: queries Core's DNS does not answer itself go out through the proxy.
                    dnsProxyOutboundTag = if (answerTunDns) plan.dnsDialerProxyTag() else null,
                    // Without a profile there is no IPv6: the strategy Android's defaults select.
                    transport = options.tcpSockopt?.let { sockopt ->
                        XrayOutboundTransportOptions(
                            directDomainStrategy = xrayDirectOutboundDomainStrategy(dnsInputs.enableIpv6, dnsInputs.enableIpv6Prefer),
                            wireguardDomainStrategy = xrayWireguardDomainStrategy(dnsInputs.enableIpv6, dnsInputs.enableIpv6Prefer),
                            tcpSockopt = sockopt,
                        )
                    },
                    mux = muxOptions ?: effectiveOptions.mux,
                    fragment = fragmentOptions ?: effectiveOptions.fragment,
                    collectTrafficStats = false,
                    fallbackPrimaryOutboundTag = plan.routeTargets[XrayTags.PROXY]?.tag ?: XrayTags.PROXY,
                    dnsOverride = effectiveOptions.dnsServers.takeIf { it.isNotEmpty() }?.let { servers ->
                        buildJsonObject {
                            put("servers", buildJsonArray { servers.forEach { add(JsonPrimitive(it)) } })
                            put("queryStrategy", "UseIPv4")
                        }
                    },
                ),
            )
            DesktopGeneratedXrayConfig(
                json = generated.json,
                amneziaWg = amneziaWgPlan?.toDesktopBridge(),
                unappliedRules = generated.unappliedRules,
            )
        }
    }

    private fun validateServer(server: ProxyServer<*>) {
        val validationIssues = server.validateFull()
        require(validationIssues.isEmpty()) {
            "Selected server is invalid: ${validationIssues.joinToString { issue -> issue.error.name }}"
        }
    }

}

internal fun DesktopServerLatencyResult?.toPlannerLatency(): String = when (this) {
    is DesktopServerLatencyResult.Success -> "$milliseconds ms"
    DesktopServerLatencyResult.Timeout -> "Timeout"
    is DesktopServerLatencyResult.Error -> "Failed"
    null -> ""
}

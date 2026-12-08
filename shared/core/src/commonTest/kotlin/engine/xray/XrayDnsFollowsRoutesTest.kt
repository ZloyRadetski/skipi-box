// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import features.proxy.server.model.Custom
import features.routing.model.RouteRule
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A domain is resolved the way its traffic leaves: directly for a Direct rule, through the proxy otherwise. */
class XrayDnsFollowsRoutesTest {
    @Test
    fun aDirectDomainAsksTheDirectDnsFirst() {
        val config = generated(rule(XrayTags.DIRECT, "domain:ru"))

        assertEquals(DirectDns, config.resolversOf("shop.ru").first())
        assertEquals(listOf(ProxyDns), config.resolversOf("example.com"))
        assertEquals(XrayTags.DIRECT, config.outboundOfDns(XrayTags.DIRECT_DNS))
        assertEquals(XrayTags.PROXY, config.outboundOfDns(XrayTags.PROXY_DNS))
    }

    @Test
    fun aProxyRuleAboveABroaderDirectRuleNeverAsksTheDirectDns() {
        val config = generated(rule(XrayTags.PROXY, "domain:secret.ru"), rule(XrayTags.DIRECT, "domain:ru"))

        assertEquals(listOf(ProxyDns), config.resolversOf("secret.ru"))
        assertEquals(DirectDns, config.resolversOf("shop.ru").first())
    }

    @Test
    fun aDirectRuleAboveABroaderProxyRuleAsksTheDirectDns() {
        val config = generated(rule(XrayTags.DIRECT, "domain:shop.ru"), rule(XrayTags.PROXY, "domain:ru"))

        assertEquals(DirectDns, config.resolversOf("shop.ru").first())
        assertEquals(listOf(ProxyDns), config.resolversOf("other.ru"))
    }

    @Test
    fun aDirectRuleForOnlySomeOfTheTrafficLeavesTheDomainOnTheProxyDns() {
        val conditional = listOf(
            rule(XrayTags.DIRECT, "domain:ru").copy(port = "443"),
            rule(XrayTags.DIRECT, "domain:ru").copy(process = listOf("app.example")),
            rule(XrayTags.DIRECT, "domain:ru").copy(network = "udp"),
            rule(XrayTags.DIRECT, "domain:ru").copy(protocol = "bittorrent"),
            rule(XrayTags.DIRECT, "domain:ru").copy(ip = listOf("10.0.0.0/8")),
        )
        conditional.forEach { rule ->
            assertEquals(listOf(ProxyDns), generated(rule).resolversOf("shop.ru"), rule.toString())
        }
    }

    @Test
    fun aProxyRuleForSomeOfTheTrafficKeepsTheDomainOnTheProxyDns() {
        val config = generated(
            rule(XrayTags.PROXY, "domain:secret.ru").copy(port = "443"),
            rule(XrayTags.DIRECT, "domain:ru"),
        )

        assertEquals(listOf(ProxyDns), config.resolversOf("secret.ru"))
    }

    @Test
    fun aDirectDefaultRouteAsksTheDirectDnsForEverythingButProxiedDomains() {
        val config = generated(rule(XrayTags.PROXY, "domain:secret.example"), default = XrayTags.DIRECT)

        assertEquals(DirectDns, config.resolversOf("anything.example").first())
        assertEquals(listOf(ProxyDns), config.resolversOf("secret.example"))
        assertEquals(XrayTags.DIRECT, config.outboundOfDns(XrayTags.DIRECT_DNS))
    }

    @Test
    fun aRuleForAllTrafficHidesTheRulesBelowIt() {
        val config = generated(
            RouteRule(outboundTag = XrayTags.PROXY, network = "tcp,udp"),
            rule(XrayTags.DIRECT, "domain:ru"),
        )

        assertEquals(listOf(ProxyDns), config.resolversOf("shop.ru"))
    }

    @Test
    fun disabledRulesDoNotCount() {
        val config = generated(rule(XrayTags.DIRECT, "domain:ru").copy(enabled = false))

        assertEquals(listOf(ProxyDns), config.resolversOf("shop.ru"))
    }

    @Test
    fun fakeDnsAnswersApplicationsOnlyForProxiedDomains() {
        val config = generated(
            rule(XrayTags.PROXY, "domain:secret.ru"),
            rule(XrayTags.DIRECT, "domain:ru"),
            fakeDns = true,
        )

        listOf("secret.ru", "example.com").forEach { domain ->
            assertEquals("fakedns", config.resolversOf(domain, fromApplication = true).first(), domain)
        }
        assertEquals(DirectDns, config.resolversOf("shop.ru", fromApplication = true).first())
        assertEquals(DirectDns, config.resolversOf("shop.ru").first())
        assertEquals(listOf(ProxyDns), config.resolversOf("secret.ru"))
    }

    @Test
    fun aDirectDomainNeverGetsAFakeAddressSoTheDirectOutboundDialsTheRealOne() {
        val config = generated(rule(XrayTags.DIRECT, "domain:geosite:yandex", "domain:ya.ru"), fakeDns = true)

        // The direct outbound looks the sniffed name up in this same DNS; a fake answer there is dialed as it is.
        assertEquals(DirectDns, config.resolversOf("ya.ru", fromApplication = true).first())
        assertEquals("fakedns", config.resolversOf("example.com", fromApplication = true).first())
    }

    @Test
    fun aDirectDefaultRouteGivesFakeAddressesOnlyToProxiedDomains() {
        val config = generated(rule(XrayTags.PROXY, "domain:secret.example"), default = XrayTags.DIRECT, fakeDns = true)

        assertEquals("fakedns", config.resolversOf("secret.example", fromApplication = true).first())
        assertEquals(DirectDns, config.resolversOf("anything.example", fromApplication = true).first())
        assertEquals(DirectDns, config.resolversOf("anything.example").first())
    }

    @Test
    fun theDirectDnsServerNameIsNotResolvedThroughItself() {
        val server = "https://dns.resolver.ru/dns-query"
        val byRule = generated(rule(XrayTags.DIRECT, "domain:ru"), directDns = server)
        val byDefault = generated(default = XrayTags.DIRECT, directDns = server)

        assertEquals(listOf(ProxyDns), byRule.resolversOf("dns.resolver.ru"))
        assertEquals(listOf(ProxyDns), byDefault.resolversOf("dns.resolver.ru"))
    }

    @Test
    fun aStrictTunnelKeepsARawServersDirectDomainsOnTheProxyDns() {
        fun config(strict: Boolean) = Json.parseToJsonElement(
            buildRawServerConfig(
                RawServerConfigInput(
                    server = Custom(
                        remarks = "Raw",
                        overrideInboundAndDns = true,
                        configJson = """{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""",
                    ),
                    inbounds = emptyList(),
                    log = buildJsonObject {},
                    buildDnsPlan = { dnsPlan() },
                    directOutbound = buildFreedomOutbound(XrayTags.DIRECT, "UseIPv4"),
                    enableLocalDns = true,
                    dnsHijackInboundTags = listOf(XrayTags.VPN_TUN_INBOUND),
                    skipiRouting = CustomSkipiRouting(domainStrategy = null, rules = { listOf(directRule) }),
                    strictFullTunnel = strict,
                    layout = RawServerConfigLayout.Compact,
                ),
            ).json,
        ).jsonObject

        assertEquals(DirectDns, config(strict = false).resolversOf("shop.ru").first())
        assertEquals(listOf(ProxyDns), config(strict = true).resolversOf("shop.ru"))
    }

    @Test
    fun aRawServerWithSkipiRulesFollowsThemToo() {
        val config = rewriteCustomXrayDnsConfigWithReport(
            CustomXrayDnsRewriteRequest(
                config = Json.parseToJsonElement("""{"outbounds":[{"tag":"proxy","protocol":"vless"}]}""").jsonObject,
                inbounds = emptyList(),
                dnsPlan = dnsPlan(),
                enableLocalDns = true,
                dnsHijackInboundTags = listOf(XrayTags.VPN_TUN_INBOUND),
                directOutbound = buildFreedomOutbound(XrayTags.DIRECT, "UseIPv4"),
                skipiRouting = CustomSkipiRouting(domainStrategy = null, rules = { listOf(directRule) }),
            ),
        ).config

        assertEquals(DirectDns, config.resolversOf("shop.ru").first())
        assertEquals(listOf(ProxyDns), config.resolversOf("example.com"))
        assertEquals(XrayTags.DIRECT, config.outboundOfDns(XrayTags.DIRECT_DNS))
    }

    private val directRule = buildJsonObject {
        put("outboundTag", XrayTags.DIRECT)
        put("domain", buildJsonArray { add(JsonPrimitive("domain:ru")) })
    }

    private fun rule(outbound: String, vararg domains: String) =
        RouteRule(outboundTag = outbound, domain = domains.toList())

    private fun dnsPlan(fakeDns: Boolean = false, directDns: String = DirectDns) = planXrayDns(
        XrayDnsPlanRequest(
            proxyDnsServers = listOf(ProxyDns),
            directDnsServers = listOf(directDns),
            appDirectDnsServers = emptyList(),
            defaultDirectDnsServers = emptyList(),
            directDnsDomains = emptyList(),
            dnsHosts = emptyList(),
            startupProxyServerDomains = emptyList(),
            enableIpv6 = false,
            enableFakeDns = fakeDns,
            fakeDnsIpPool = "",
            fakeDnsPoolSize = 0,
            tunDns = "172.19.0.2",
            fallbackDnsServer = "8.8.8.8",
        ),
    )

    private fun generated(
        vararg rules: RouteRule,
        default: String = XrayTags.PROXY,
        fakeDns: Boolean = false,
        directDns: String = DirectDns,
    ): JsonObject {
        val targets = listOf(XrayTags.PROXY, XrayTags.DIRECT, XrayTags.BLOCK)
            .associateWith { tag -> XrayRouteTarget(tag, XrayRouteTargetKind.Outbound) }
        val result = buildGeneratedXrayConfig(
            XrayGeneratedConfigInput(
                outboundPlan = XrayOutboundPlan(
                    proxyOutbounds = listOf(
                        XrayProxyOutboundServer(
                            tag = XrayTags.PROXY,
                            customOutbound = buildJsonObject {
                                put("tag", XrayTags.PROXY)
                                put("protocol", "socks")
                            },
                        ),
                    ),
                    balancers = emptyList(),
                    observatorySelectors = emptyList(),
                    routeTargets = targets,
                    dnsHostServers = emptyList(),
                    observatoryProbeUrl = null,
                    observatoryProbeInterval = null,
                    observatoryProbeTimeout = null,
                ),
                dnsPlan = dnsPlan(fakeDns, directDns),
                log = buildJsonObject {},
                inbounds = emptyList(),
                routeDomainStrategy = 1,
                routeRules = rules.toList(),
                defaultRouteOutboundTag = default,
                enableLocalDns = true,
                dnsHijackInboundTags = listOf(XrayTags.VPN_TUN_INBOUND),
                ruleValidator = object : XrayRoutingRuleValidator {
                    override fun isDomainRuleValid(rule: String) = true
                    override fun isIpRuleValid(rule: String) = true
                },
            ),
        )
        return Json.parseToJsonElement(result.json).jsonObject
    }

    /**
     * The servers Xray asks for [domain], in order, as its `sortClients` picks them: servers whose domains match,
     * then the fallback ones, up to a `finalQuery` server. FakeDNS answers only queries [fromApplication].
     */
    private fun JsonObject.resolversOf(domain: String, fromApplication: Boolean = false): List<String> {
        val servers = getValue("dns").jsonObject.getValue("servers").jsonArray
        val (matched, others) = servers.partition { server ->
            server is JsonObject && (server["domains"] as? JsonArray).orEmpty().any { rule ->
                val suffix = rule.jsonPrimitive.content.removePrefix("domain:")
                domain == suffix || domain.endsWith(".$suffix")
            }
        }
        val asked = mutableListOf<String>()
        for (server in matched + others.filterNot { it.flag("skipFallback") }) {
            asked += (server as? JsonObject)?.getValue("address")?.jsonPrimitive?.content ?: server.jsonPrimitive.content
            if (server.flag("finalQuery")) break
        }
        assertTrue(asked.isNotEmpty())
        return asked.filter { address -> fromApplication || address != "fakedns" }.distinct()
    }

    private fun JsonElement.flag(name: String): Boolean =
        ((this as? JsonObject)?.get(name) as? JsonPrimitive)?.booleanOrNull == true

    private fun JsonObject.outboundOfDns(dnsTag: String): String? =
        getValue("routing").jsonObject.getValue("rules").jsonArray.map { it.jsonObject }
            .firstOrNull { rule -> (rule["inboundTag"] as? JsonArray).orEmpty().any { it.jsonPrimitive.content == dnsTag } }
            ?.getValue("outboundTag")?.jsonPrimitive?.content

    private companion object {
        const val ProxyDns = "8.8.4.4"
        const val DirectDns = "77.88.8.8"
    }
}

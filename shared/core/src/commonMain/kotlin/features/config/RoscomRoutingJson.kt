// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import engine.network.isIpOrCidrAddress
import engine.xray.isSupportedXrayDnsServer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A geo-resource preset available to a platform importing a routing profile. */
data class RoscomRoutingResourceSource(
    val id: Int,
    val geoIpUrl: String,
    val geoSiteUrl: String,
)

/**
 * Converter for the Happ/Incy subscription routing payload.
 *
 * Providers ship routing as `happ://routing/onadd/{base64}` or
 * `incy://routing/onadd/{base64}` links (also plain JSON in headers). The
 * base64 decodes to a JSON document with grouped rule lists, DNS settings and
 * geo resource URLs. This file detects that format and converts it into a
 * regular Shadowrocket profile so platform import code can take over.
 */

private val RoscomRoutingJsonFormat = Json { ignoreUnknownKeys = true }

private const val RoutingKeyName = "Name"
private const val RoutingKeyRouteOrder = "RouteOrder"
private const val RoutingKeyGlobalProxy = "GlobalProxy"
private const val RoutingKeyFakeDns = "FakeDNS"
private const val RoutingKeyDnsHosts = "DnsHosts"
private const val RoutingKeyGeoIpUrl = "Geoipurl"
private const val RoutingKeyGeoSiteUrl = "Geositeurl"

/** Recognized route group names inside [RoutingKeyRouteOrder]. */
private val RoutingGroups = setOf("block", "proxy", "direct")

/** Detects the Happ/Incy routing JSON document; returns it parsed or null. */
fun String.toRoscomRoutingJsonOrNull(): JsonObject? {
    val trimmed = trim()
    if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
    val json = runCatching { RoscomRoutingJsonFormat.parseToJsonElement(trimmed) }
        .getOrNull() as? JsonObject
        ?: return null
    // RouteOrder plus at least one rule group is specific enough to avoid
    // misclassifying unrelated JSON documents.
    if (!json.containsKey(RoutingKeyRouteOrder)) return null
    val hasRuleGroup = listOf("DirectSites", "ProxySites", "BlockSites", "DirectIp", "ProxyIp", "BlockIp")
        .any(json::containsKey)
    return json.takeIf { hasRuleGroup }
}

/**
 * Converts a detected routing JSON document into a complete Shadowrocket
 * profile ([Rule] section plus the SKIPI settings it can express).
 *
 * Resource source IDs stay platform-defined. This makes the converter usable
 * by Android and Desktop without encoding Android preferences in shared code.
 */
fun JsonObject.toRoscomRoutingShadowrocketConf(
    fallbackName: String,
    resourceSources: List<RoscomRoutingResourceSource>,
    customResourceSourceId: Int,
): String {
    val name = (string(RoutingKeyName)?.trim().takeUnless { it.isNullOrBlank() } ?: fallbackName)
        .asSingleProfileLine()
    val globalProxy = bool(RoutingKeyGlobalProxy, default = true)
    val order = string(RoutingKeyRouteOrder)?.trim()?.lowercase()
        ?.split('-')
        ?.map(String::trim)
        ?.filter { it in RoutingGroups }
        .orEmpty()
        .ifEmpty { listOf("block", "proxy", "direct") }

    val rules = buildList {
        order.forEach { group ->
            when (group) {
                "block" -> appendGroupRules(json = this@toRoscomRoutingShadowrocketConf, sitesKey = "BlockSites", ipsKey = "BlockIp", policy = "REJECT")
                "proxy" -> appendGroupRules(json = this@toRoscomRoutingShadowrocketConf, sitesKey = "ProxySites", ipsKey = "ProxyIp", policy = "PROXY")
                "direct" -> appendGroupRules(json = this@toRoscomRoutingShadowrocketConf, sitesKey = "DirectSites", ipsKey = "DirectIp", policy = "DIRECT")
            }
        }
        add("FINAL," + if (globalProxy) "PROXY" else "DIRECT")
    }

    val proxyDns = dnsServer(typeKey = "RemoteDNSType", domainKey = "RemoteDNSDomain", ipKey = "RemoteDNSIP", legacyKey = "RemoteDns")
    val directDns = dnsServer(typeKey = "DomesticDNSType", domainKey = "DomesticDNSDomain", ipKey = "DomesticDNSIP", legacyKey = "DomesticDns")
    val geoIpUrl = string(RoutingKeyGeoIpUrl)?.trim()?.takeIf(String::isSingleHttpUrl).orEmpty()
    val geositeUrl = string(RoutingKeyGeoSiteUrl)?.trim()?.takeIf(String::isSingleHttpUrl).orEmpty()

    val skipiLines = buildList {
        add("profile-name = $name")
        proxyDns?.let { add("proxy-dns = $it") }
        directDns?.let { add("direct-dns = $it") }
        dnsHosts().forEach { host -> add("dns-hosts = $host") }
        string(RoutingKeyFakeDns)?.let { add("fake-dns = ${it.trim().equals("true", ignoreCase = true)}") }
        domainStrategyValue()?.let { add("route-domain-strategy = $it") }
        if (geoIpUrl.isNotEmpty() || geositeUrl.isNotEmpty()) {
            // Custom URLs are only honored while source == custom, so select a
            // matching preset when possible and fall back to the caller's
            // portable custom-source ID otherwise.
            val preset = resourceSources.firstOrNull { source ->
                (geoIpUrl.isEmpty() || source.geoIpUrl == geoIpUrl) &&
                    (geositeUrl.isEmpty() || source.geoSiteUrl == geositeUrl)
            }
            add("resource-source = ${preset?.id ?: customResourceSourceId}")
            if (geoIpUrl.isNotEmpty()) add("resource-geoip-url = $geoIpUrl")
            if (geositeUrl.isNotEmpty()) add("resource-geosite-url = $geositeUrl")
        }
    }

    return buildString {
        appendLine("# profile-name: $name")
        appendLine("[Rule]")
        rules.forEach(::appendLine)
        appendLine("[SKIPI]")
        skipiLines.forEach(::appendLine)
    }
}

private fun MutableList<String>.appendGroupRules(json: JsonObject, sitesKey: String, ipsKey: String, policy: String) {
    json.stringList(sitesKey).forEach { value -> routingValueToShadowrocketRule(value, policy, fromIpList = false)?.let(::add) }
    json.stringList(ipsKey).forEach { value -> routingValueToShadowrocketRule(value, policy, fromIpList = true)?.let(::add) }
}

/**
 * Maps one routing JSON value onto a Shadowrocket rule line. Geosite and ext
 * references in a site list use SKIPI's existing DOMAIN-SET type, while an
 * ext file in an IP list is a GEOIP file; geo tags become GEOIP, addresses and
 * CIDR blocks become IP-CIDR / IP-CIDR6, Xray domain prefixes keep their match
 * kind and bare domains are treated as suffixes.
 */
private fun routingValueToShadowrocketRule(value: String, policy: String, fromIpList: Boolean): String? {
    val trimmed = value.trim()
    return when {
        trimmed.isEmpty() -> null
        // A comma would change the policy, a line break would add lines, " //" would start the name of the rule.
        // Parentheses stay: regexp values use them and a plain rule line reads them as part of the value.
        trimmed.any { it == ',' || it == '\r' || it == '\n' } || " //" in trimmed -> null
        trimmed.startsWith("geoip:", ignoreCase = true) -> "GEOIP,${trimmed.substringAfter(':')},$policy"
        trimmed.startsWith("ext:", ignoreCase = true) ->
            if (fromIpList) "GEOIP,$trimmed,$policy" else "DOMAIN-SET,$trimmed,$policy"

        trimmed.startsWith("geosite:", ignoreCase = true) || trimmed.startsWith("regexp:", ignoreCase = true) ->
            "DOMAIN-SET,$trimmed,$policy"

        trimmed.startsWith("full:", ignoreCase = true) -> "DOMAIN,${trimmed.substringAfter(':')},$policy"
        trimmed.startsWith("domain:", ignoreCase = true) -> "DOMAIN-SUFFIX,${trimmed.substringAfter(':')},$policy"
        trimmed.startsWith("keyword:", ignoreCase = true) -> "DOMAIN-KEYWORD,${trimmed.substringAfter(':')},$policy"
        isIpOrCidrAddress(trimmed) -> "${if (':' in trimmed) "IP-CIDR6" else "IP-CIDR"},$trimmed,$policy"
        trimmed.contains('/') -> "IP-CIDR,$trimmed,$policy"
        else -> "DOMAIN-SUFFIX,$trimmed,$policy"
    }
}

/** Resolves one remote/domestic DNS entry without serializing an unsupported Xray transport. */
private fun JsonObject.dnsServer(typeKey: String, domainKey: String, ipKey: String, legacyKey: String): String? {
    val type = string(typeKey)?.trim()?.lowercase().orEmpty()
    val domain = string(domainKey)?.trim().orEmpty()
    val ip = string(ipKey)?.trim().orEmpty()
    val legacy = string(legacyKey)?.trim().orEmpty()

    val candidates = buildList {
        when {
            type in setOf("doh", "https") && domain.isNotEmpty() -> {
                add(if ("://" in domain) domain else "https://$domain/dns-query")
            }

            // Xray does not provide DoT or remote DoQ in this DNS module.
            // Preserve an explicitly supplied supported URL, otherwise use
            // the provider's plain IP fallback rather than generating a
            // non-working tls:// or quic:// entry.
            type in setOf("dot", "tls", "doq", "quic") && "://" in domain -> add(domain)
            domain.isNotEmpty() -> add(domain)
        }
        if (ip.isNotEmpty()) add(ip)
        if (legacy.isNotEmpty()) add(legacy)
    }

    return candidates.firstNotNullOfOrNull { candidate -> candidate.supportedXrayDnsServersOrNull() }
}

private fun String.supportedXrayDnsServersOrNull(): String? {
    return split(',')
        .map(String::trim)
        .filter { server -> server.none { it == '\r' || it == '\n' } && isSupportedXrayDnsServer(server) }
        .distinct()
        .joinToString(",")
        .takeIf(String::isNotEmpty)
}

private fun JsonObject.dnsHosts(): List<String> {
    val hostsObject = this[RoutingKeyDnsHosts] as? JsonObject ?: return emptyList()
    return hostsObject.mapNotNull { (host, value) ->
        val address = (value as? JsonPrimitive)?.takeIf { it != JsonNull }?.content?.trim().orEmpty()
        "$host:$address".takeIf { entry ->
            host.isNotBlank() && address.isNotEmpty() && entry.none { it == '\r' || it == '\n' }
        }
    }
}

/**
 * Maps the provider's DomainStrategy onto SKIPI's Xray routing domain
 * strategy so the provider's resolution order is respected instead of
 * silently falling back to AsIs.
 */
private fun JsonObject.domainStrategyValue(): String? {
    val raw = string("DomainStrategy")?.trim()?.lowercase().orEmpty()
    return when (raw) {
        "asis", "as-is" -> "AsIs"
        "ipondemand", "ip-on-demand" -> "IPOnDemand"
        "ipifnonmatch", "ip-if-non-match" -> "IPIfNonMatch"
        else -> null
    }
}

private fun JsonObject.string(key: String): String? {
    return (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
}

private fun JsonObject.stringList(key: String): List<String> {
    return (this[key] as? JsonArray)
        ?.mapNotNull { element -> (element as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.trim() }
        .orEmpty()
        .filter(String::isNotEmpty)
}

private fun JsonObject.bool(key: String, default: Boolean): Boolean {
    return string(key)?.trim()?.let { it.equals("true", ignoreCase = true) || it == "1" } ?: default
}

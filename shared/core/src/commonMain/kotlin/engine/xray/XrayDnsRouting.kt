// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The DNS section and the routing rules it needs. */
internal class XrayRoutedDns(val plan: XrayDnsPlan, val rules: JsonArray)

/**
 * Resolves each domain the way [rules] send its traffic: through the direct DNS when it leaves directly, through
 * the proxy DNS otherwise.
 *
 * Xray asks the servers whose domains match in the order they are listed, so listing them in rule order gives the
 * first matching rule the decision, as in routing. `finalQuery` keeps a proxied domain from reaching the direct DNS
 * of a broader rule below it when the proxy DNS fails.
 */
internal fun XrayDnsPlan.followingRoutes(rules: JsonArray): XrayRoutedDns {
    val unchanged = XrayRoutedDns(this, rules)
    if (proxyServers.isEmpty() || directServers.isEmpty()) return unchanged
    val routes = rules.toDomainRoutes()
    if (routes.groups.isEmpty() && !routes.directByDefault) return unchanged

    // The direct DNS cannot look up its own name.
    val directServerNames = directServers.mapNotNull { server ->
        server.remoteXrayDnsHostOrNull()?.let { host -> "domain:$host" }
    }
    val groups = buildList {
        if (directServerNames.isNotEmpty()) add(DomainRouteGroup(direct = false, domains = directServerNames))
        addAll(routes.groups)
    }
    val fallbackStart = servers.size - proxyServers.size
    val routedServers = buildJsonArray {
        // Everything that is not listed goes out directly, so no unlisted name gets a fake address either.
        servers.take(fallbackStart)
            .filterNot { server -> routes.directByDefault && server.isFakeDnsServer() }
            .forEach(::add)
        groups.forEach { group -> dnsServersOf(group).forEach(::add) }
        if (routes.directByDefault) {
            directServers.forEach { server ->
                add(
                    buildJsonObject {
                        put("address", server)
                        put("tag", XrayTags.DIRECT_DNS)
                    },
                )
            }
        }
        servers.drop(fallbackStart).forEach(::add)
    }
    return XrayRoutedDns(copy(servers = routedServers), rules.withDirectDnsRoute())
}

private fun XrayDnsPlan.dnsServersOf(group: DomainRouteGroup): List<JsonObject> {
    val domains = group.domains.toJsonStringArray()
    val upstreams = if (group.direct) directServers else proxyServers
    return buildList {
        // Proxied names get fake addresses, which carry the domain to routing. A direct name never does: the direct
        // outbound looks the sniffed name up in this DNS and would dial the fake address, so it is answered by the
        // direct DNS with the real one.
        if (fakeDns != null && !group.direct) {
            add(
                buildJsonObject {
                    put("address", "fakedns")
                    put("domains", domains)
                    put("skipFallback", true)
                },
            )
        }
        upstreams.forEachIndexed { index, server ->
            add(
                buildJsonObject {
                    put("address", server)
                    put("domains", domains)
                    put("skipFallback", true)
                    if (group.direct) {
                        put("tag", XrayTags.DIRECT_DNS)
                    } else if (index == upstreams.lastIndex) {
                        put("finalQuery", true)
                    }
                },
            )
        }
    }
}

private fun JsonElement.isFakeDnsServer(): Boolean = (this as? JsonPrimitive)?.content == "fakedns"

private class DomainRouteGroup(val direct: Boolean, val domains: List<String>)

private class DomainRoutes(val groups: List<DomainRouteGroup>, val directByDefault: Boolean)

/** Domains of the rules in order, neighbours with the same way out joined, without the ones the default covers. */
private fun JsonArray.toDomainRoutes(): DomainRoutes {
    val groups = mutableListOf<DomainRouteGroup>()
    var directByDefault = false
    for (element in this) {
        val rule = element as? JsonObject ?: continue
        // Rules of SKIPI's own inbounds (DNS and loopbacks) do not route application traffic.
        if ("inboundTag" in rule) continue
        val direct = rule.stringValue("outboundTag") == XrayTags.DIRECT
        val domains = rule.arrayValue("domain").orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
        val partial = rule.matchesOnlySomeTraffic()
        if (domains.isEmpty()) {
            if (partial) continue
            directByDefault = direct
            break
        }
        // Part of the domain's traffic may still go through the proxy, so its name does too.
        if (direct && partial) continue
        val previous = groups.lastOrNull()
        if (previous != null && previous.direct == direct) {
            groups[groups.lastIndex] = DomainRouteGroup(direct, (previous.domains + domains).distinct())
        } else {
            groups += DomainRouteGroup(direct, domains)
        }
    }
    return DomainRoutes(groups.dropLastWhile { group -> group.direct == directByDefault }, directByDefault)
}

private fun JsonObject.matchesOnlySomeTraffic(): Boolean {
    val networks = stringValue("network")?.split(',')?.map(String::trim)
    return listOf("ip", "process", "port", "protocol").any { key -> key in this } ||
        (networks != null && !networks.containsAll(listOf("tcp", "udp")))
}

private fun JsonArray.withDirectDnsRoute(): JsonArray {
    val present = any { rule ->
        (rule as? JsonObject)?.arrayValue("inboundTag").orEmpty()
            .any { tag -> (tag as? JsonPrimitive)?.content == XrayTags.DIRECT_DNS }
    }
    if (present) return this
    val route = buildDnsUpstreamRoute(
        XrayTags.DIRECT_DNS,
        XrayRouteTarget(XrayTags.DIRECT, XrayRouteTargetKind.Outbound),
    )
    // Next to SKIPI's other inbound rules, above everything that routes applications.
    val position = indexOfFirst { rule -> rule is JsonObject && "inboundTag" !in rule }.takeIf { it >= 0 } ?: size
    return JsonArray(take(position) + route + drop(position))
}

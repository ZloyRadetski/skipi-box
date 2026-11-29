// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** Untrusted values must never add lines or sections to a profile. */
class ShadowrocketInjectionTest {
    private val lineBreaks = listOf("\n", "\r", "\r\n")
    private val injectedDns = "192.0.2.66"

    private fun payload(prefix: String, lineBreak: String) =
        "$prefix$lineBreak[SKIPI]${lineBreak}proxy-dns = $injectedDns"

    private fun assertNotInjected(conf: String, context: String) {
        assertFalse(
            conf.lines().any { it.trim() == "proxy-dns = $injectedDns" },
            "$context injected a line into:\n$conf",
        )
    }

    private fun String.asJsonString() = "\"" + replace("\r", "\\r").replace("\n", "\\n") + "\""

    private fun roscom(fields: String, fallbackName: String = "Fallback"): String =
        """{"RouteOrder":"block-proxy-direct",$fields}""".toRoscomRoutingJsonOrNull()!!
            .toRoscomRoutingShadowrocketConf(fallbackName, emptyList(), 5)

    @Test
    fun roscomNamesRulesAndHostsCannotAddLines() {
        lineBreaks.forEach { br ->
            val rules = """"ProxySites":["a.example.com"]"""
            assertNotInjected(roscom("""$rules,"Name":${payload("Name", br).asJsonString()}"""), "Name")
            assertNotInjected(roscom(rules, fallbackName = payload("Name", br)), "fallback name")
            listOf("ProxySites", "DirectSites", "BlockSites", "DirectIp").forEach { key ->
                listOf("b.example.com", "domain:b.example.com", "geoip:private", "ext:geoip.dat:private").forEach { value ->
                    assertNotInjected(roscom(""""$key":[${payload(value, br).asJsonString()}]"""), "$key $value")
                }
            }
            assertNotInjected(
                roscom("""$rules,"DnsHosts":{${payload("a.example.com", br).asJsonString()}:"192.0.2.1"}"""),
                "DnsHosts name",
            )
            assertNotInjected(
                roscom("""$rules,"DnsHosts":{"a.example.com":${payload("192.0.2.1", br).asJsonString()}}"""),
                "DnsHosts address",
            )
            assertNotInjected(
                roscom(
                    """$rules,"RemoteDNSType":"DoH",""" +
                        """"RemoteDNSDomain":${payload("https://dns.example.com/dns-query", br).asJsonString()}""",
                ),
                "RemoteDNSDomain",
            )
            listOf("Geoipurl", "Geositeurl").forEach { key ->
                assertNotInjected(
                    roscom("""$rules,"$key":${payload("https://example.com/geo.dat", br).asJsonString()}"""),
                    key,
                )
            }
        }
    }

    @Test
    fun roscomGeoResourceUrlsMustBeHttp() {
        val conf = roscom(
            """"ProxySites":["a.example.com"],"Geoipurl":"file:///etc/geoip.dat",""" +
                """"Geositeurl":"ftp://example.com/geosite.dat"""",
        )

        assertNull(conf.shadowrocketSectionValue("SKIPI", "resource-geoip-url"))
        assertNull(conf.shadowrocketSectionValue("SKIPI", "resource-geosite-url"))
    }

    @Test
    fun roscomRuleValuesCannotCarryARemarkSeparator() {
        val conf = roscom(""""ProxySites":["a.example.com // b"]""")

        assertFalse(conf.contains("a.example.com // b"), conf)
    }

    @Test
    fun v2rayNgValuesAndNamesCannotAddLines() {
        lineBreaks.forEach { br ->
            listOf(
                "domain" to "domain:a.example.com",
                "domain" to "geosite:private",
                "domain" to "plain.example.com",
                "ip" to "geoip:private",
                "ip" to "ext:geoip.dat:private",
                "protocol" to "tls",
            ).forEach { (field, value) ->
                val conf = """[{"outboundTag":"direct","$field":[${payload(value, br).asJsonString()}]}]"""
                    .toV2RayNgRoutingConfOrNull("Config")!!
                assertNotInjected(conf, "$field $value")
            }
            val named = """[{"outboundTag":"direct","ip":["192.0.2.0/24"]}]"""
                .toV2RayNgRoutingConfOrNull(payload("Name", br))!!
            assertNotInjected(named, "name")
        }
    }

    @Test
    fun v2rayNgRuleValuesCannotCarryARemarkSeparator() {
        val conf = """[{"outboundTag":"direct","domain":["domain:a.example.com // b"]}]"""
            .toV2RayNgRoutingConfOrNull("Config")!!

        assertFalse(conf.contains("a.example.com // b"), conf)
    }

    @Test
    fun routingTableRowsNeverWriteALineBreakOrAnExtraRemarkIntoTheirValues() {
        lineBreaks.forEach { br ->
            listOf(
                RoutingTableRow(domains = listOf(payload("domain:a.example.com", br), "domain:b.example.com")),
                RoutingTableRow(ips = listOf(payload("geoip:private", br), "192.0.2.0/24")),
                RoutingTableRow(processes = listOf(payload("app", br), "other")),
                RoutingTableRow(protocols = listOf(payload("tls", br), "http")),
                RoutingTableRow(name = payload("Name", br), domains = listOf("domain:b.example.com")),
            ).forEach { row ->
                val line = row.toShadowrocketLineOrNull()?.line.orEmpty()
                assertFalse(line.contains('\n') || line.contains('\r'), "$row wrote $line")
            }
        }
        val line = RoutingTableRow(domains = listOf("domain:a.example.com // b", "domain:c.example.com"))
            .toShadowrocketLineOrNull()?.line.orEmpty()
        assertFalse(line.contains(" // "), line)
    }

    /** A mutator may refuse the value or neutralise it; either way no line is added. */
    @Test
    fun profileMutatorsCannotBeUsedToAddLines() {
        val base = "[General]\nipv6 = true\n\n[Rule]\nFINAL,PROXY\n\n[Proxy Group]\nA = select, One\n\n[SKIPI]\nprofile-name = P\n"
        val ruleLine = base.lines().indexOf("FINAL,PROXY") + 1
        val groupLine = base.lines().indexOf("A = select, One") + 1
        lineBreaks.forEach { br ->
            val value = payload("v", br)
            val mutations: List<Pair<String, () -> String>> = listOf(
                "general value" to { base.withShadowrocketGeneralValue("dns-server", value) },
                "general key" to { base.withShadowrocketGeneralValue(value, "1") },
                "section value" to { base.withShadowrocketSectionValue("SKIPI", "profile-name", value) },
                "section key" to { base.withShadowrocketSectionValue("SKIPI", value, "1") },
                "section name" to { base.withShadowrocketSectionValue(value, "key", "1") },
                "section lines" to { base.withShadowrocketSectionLines("SKIPI", listOf(value)) },
                "section lines name" to { base.withShadowrocketSectionLines(value, listOf("a = b")) },
                "rule line" to { base.withShadowrocketRuleLine(ruleLine, value) },
                "rule added" to { base.withShadowrocketRuleAdded(value) },
                "group line" to { base.withShadowrocketProxyGroupLine(groupLine, value) },
                "group added" to { base.withShadowrocketProxyGroupAdded(value) },
            )
            mutations.forEach { (name, mutate) ->
                runCatching(mutate).getOrNull()?.let { updated -> assertNotInjected(updated, name) }
            }
        }
    }
}

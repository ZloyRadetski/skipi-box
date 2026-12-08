// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GeoReferencesTest {
    @Test
    fun everyCategoryTheConfigReadsIsCollectedByItsFile() {
        val config = """
            {
              "dns": {
                "hosts": { "geosite:category-ads-all": "127.0.0.1" },
                "servers": [ { "address": "1.1.1.1", "domains": ["geosite:Google"], "expectIPs": ["geoip:!ru"] } ]
              },
              "routing": {
                "rules": [
                  { "domain": ["geosite:google@cn", "domain:example.org", "ext:my-list:Work"], "outboundTag": "proxy" },
                  { "ip": ["geoip:private", "geoip:RU", "10.0.0.0/8", "ext:custom.dat:office"], "outboundTag": "direct" },
                  { "domain": ["geosite:geolocation-!cn"] }
                ]
              }
            }
        """.trimIndent()

        assertEquals(
            mapOf(
                "geosite.dat" to setOf("category-ads-all", "google", "geolocation-!cn"),
                "geoip.dat" to setOf("ru", "private"),
                "my-list.dat" to setOf("work"),
                "custom.dat" to setOf("office"),
            ),
            geoReferencesOf(config),
        )
    }

    @Test
    fun aConfigWithoutGeoRulesReadsNoFile() {
        assertEquals(emptyMap(), geoReferencesOf("""{"routing":{"rules":[{"domain":["domain:x.org"]}]}}"""))
    }

    @Test
    fun aReferenceThatCouldNameAnotherPathIsIgnored() {
        assertNull(geoReferenceOf("geosite:../x:y"))
        assertNull(geoReferenceOf("ext:../secret:tag"))
        assertNull(geoReferenceOf("ext::tag"))
        assertNull(geoReferenceOf("geoip:"))
        assertEquals(GeoReference("geosite.dat", "youtube"), geoReferenceOf("  geosite:YouTube "))
    }

    @Test
    fun aSkipiProfileConfigNamesItsCategoriesInItsRules() {
        val config = """
            # SKIPI configuration
            [General]
            dns-server = https://1.1.1.1/dns-query
            [Rule]
            GEOSITE,category-ru,DIRECT
            GEOIP,RU,DIRECT,no-resolve
            # GEOSITE,commented-out,PROXY
            AND,((GEOSITE,Google),(DST-PORT,443)),PROXY
            GEOSITE,ext:extra.dat:Ads,REJECT
            DOMAIN-SUFFIX,geosite.example,PROXY
            [Host]
            geosite:category-ads-all = 0.0.0.0
        """.trimIndent()

        assertEquals(
            mapOf(
                "geosite.dat" to setOf("category-ru", "google", "category-ads-all"),
                "geoip.dat" to setOf("ru"),
                "extra.dat" to setOf("ads"),
            ),
            geoReferencesInProfileConfig(config),
        )
    }

    @Test
    fun aJsonProfileConfigIsReadAsJson() {
        assertEquals(
            mapOf("geoip.dat" to setOf("private")),
            geoReferencesInProfileConfig("""{"routing":{"rules":[{"ip":["geoip:private"]}]}}"""),
        )
    }
}


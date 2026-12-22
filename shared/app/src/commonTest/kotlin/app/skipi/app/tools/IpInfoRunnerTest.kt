// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IpInfoRunnerTest {
    private class FakeHttp(val bodies: Map<String, String>) : DiagnosticsHttpClient {
        override suspend fun getText(url: String, accept: String): String? = bodies[url]
    }

    private val geoJson = """
        {"ip":"203.0.113.9","success":true,"type":"IPv4","country":"Germany","country_code":"DE",
         "city":"Berlin","connection":{"asn":24940,"isp":"Hetzner","org":"Hetzner Online"}}
    """.trimIndent()

    @Test
    fun combinesExplicitAddressesWithGeoOfTheCurrentConnection() = runTest {
        val http = FakeHttp(
            mapOf(
                "https://api.ipify.org" to " 203.0.113.9 ",
                "https://api64.ipify.org" to "2001:db8::1",
                "https://ipwho.is" to geoJson,
            ),
        )

        val data = IpInfoRunner(http, isVpnTunnel = true).fetch()

        assertEquals("203.0.113.9", data.ipv4)
        assertEquals("2001:db8::1", data.ipv6)
        assertEquals("Berlin", data.city)
        assertEquals("🇩🇪", data.flagEmoji)
        assertTrue(data.isVpnTunnel)
    }

    @Test
    fun fallsBackToGeoLookupByExplicitIpWhenRootGeoFails() = runTest {
        val http = FakeHttp(
            mapOf(
                "https://api.ipify.org" to "203.0.113.9",
                "https://ipwho.is/203.0.113.9" to geoJson,
            ),
        )

        val data = IpInfoRunner(http, isVpnTunnel = false).fetch()

        assertEquals("Berlin", data.city)
        assertNull(data.ipv6)
    }

    @Test
    fun returnsMinimalModelWhenGeoIsUnavailableButAddressKnown() = runTest {
        val http = FakeHttp(mapOf("https://api.ipify.org" to "203.0.113.9"))

        val data = IpInfoRunner(http, isVpnTunnel = false).fetch()

        assertEquals("203.0.113.9", data.ipv4)
        assertEquals("", data.country)
    }

    @Test
    fun noDataFailsWithMessageThatNamesTheTunnelWhenOneIsUsed() = runTest {
        val empty = FakeHttp(emptyMap())

        val tunnel = assertFailsWith<IpInfoFailure> { IpInfoRunner(empty, isVpnTunnel = true).fetch() }
        val offline = assertFailsWith<IpInfoFailure> { IpInfoRunner(empty, isVpnTunnel = false).fetch() }

        assertEquals("VPN tunnel is up but passes no traffic", tunnel.message)
        assertTrue(tunnel.isTunnelIssue)
        assertEquals("No internet connection", offline.message)
    }

    private class RecordingHttp(val bodies: Map<String, String>) : DiagnosticsHttpClient {
        val requested = mutableListOf<String>()
        override suspend fun getText(url: String, accept: String): String? {
            requested += url
            return bodies[url]
        }
    }

    private val notAddresses = listOf(
        "<html><body>Sign in to the network</body></html>",
        "203.0.113.9/../me?fields=ip",
        "203.0.113.9?output=xml",
        "999.999.999.999",
        "login:required",
    )

    private val allowedUrls = setOf("https://api.ipify.org", "https://api64.ipify.org", "https://ipwho.is")

    @Test
    fun anAnswerThatIsNotAnAddressIsNeverPutIntoTheGeoUrl() = runTest {
        for (junk in notAddresses) {
            val http = RecordingHttp(mapOf("https://api.ipify.org" to junk, "https://api64.ipify.org" to junk))

            val failure = runCatching { IpInfoRunner(http, isVpnTunnel = false).fetch() }.exceptionOrNull()

            assertEquals(allowedUrls, http.requested.toSet(), junk)
            assertTrue(failure is IpInfoFailure, "$junk: $failure")
        }
    }

    @Test
    fun anAnswerThatIsNotAnAddressIsNotShownAsOne() = runTest {
        for (junk in notAddresses) {
            val http = RecordingHttp(
                mapOf(
                    "https://api.ipify.org" to junk,
                    "https://api64.ipify.org" to junk,
                    "https://ipwho.is" to geoJson,
                ),
            )

            val data = IpInfoRunner(http, isVpnTunnel = false).fetch()

            assertEquals("203.0.113.9", data.ipv4, junk)
            assertNull(data.ipv6, junk)
        }
    }

    @Test
    fun aValidIpv6AnswerStandsInForAnUnusableIpv4One() = runTest {
        val http = RecordingHttp(
            mapOf(
                "https://api.ipify.org" to "<html>blocked</html>",
                "https://api64.ipify.org" to "2001:db8::1\n",
                "https://ipwho.is/2001:db8::1" to geoJson,
            ),
        )

        val data = IpInfoRunner(http, isVpnTunnel = false).fetch()

        assertEquals("2001:db8::1", data.ipv6)
        assertEquals("Berlin", data.city)
        assertEquals(allowedUrls + "https://ipwho.is/2001:db8::1", http.requested.toSet())
    }

    private val otherExitGeoJson = """
        {"ip":"198.51.100.4","success":true,"type":"IPv4","country":"Finland","country_code":"FI","city":"Helsinki"}
    """.trimIndent()

    /** A balancer or a routing rule can send the two services through different servers. */
    @Test
    fun theCountryIsTheOneOfTheShownAddressWhenTheServicesSawDifferentExits() = runTest {
        val http = FakeHttp(
            mapOf(
                "https://api.ipify.org" to "203.0.113.9",
                "https://ipwho.is" to otherExitGeoJson,
                "https://ipwho.is/203.0.113.9" to geoJson,
            ),
        )

        val data = IpInfoRunner(http, isVpnTunnel = true).fetch()

        assertEquals("203.0.113.9", data.ipv4)
        assertEquals("Germany", data.country)
        assertEquals("Berlin", data.city)
    }

    @Test
    fun anAddressIsNeverPairedWithTheCountryOfAnotherOneWhenItsOwnIsUnknown() = runTest {
        val http = FakeHttp(
            mapOf(
                "https://api.ipify.org" to "203.0.113.9",
                "https://ipwho.is" to otherExitGeoJson,
            ),
        )

        val data = IpInfoRunner(http, isVpnTunnel = true).fetch()

        assertEquals("198.51.100.4", data.ipv4)
        assertEquals("Finland", data.country)
    }

    @Test
    fun matchingAnswersNeedNoSecondGeoRequest() = runTest {
        val http = RecordingHttp(
            mapOf(
                "https://api.ipify.org" to "203.0.113.9",
                "https://api64.ipify.org" to "2001:db8::1",
                "https://ipwho.is" to geoJson.replace("203.0.113.9", "2001:DB8::1").replace("IPv4", "IPv6"),
            ),
        )

        val data = IpInfoRunner(http, isVpnTunnel = true).fetch()

        assertEquals("203.0.113.9", data.ipv4)
        assertEquals("Berlin", data.city)
        assertEquals(allowedUrls, http.requested.toSet())
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SubscriptionAddressHeadersTest {
    private fun metadata(headers: Map<String, String> = emptyMap(), body: String = "vless://u@h:443#A") =
        SubscriptionFetchResponse(body = body, headers = headers).subscriptionMetadata()

    @Test
    fun theFallbackUrlComesFromItsHeaderOrABodyLine() {
        assertEquals(
            "https://backup.example.net/sub/abc",
            metadata(mapOf("Skipi-Fallback-Url" to " https://backup.example.net/sub/abc ")).fallbackUrl,
        )
        assertEquals(
            "https://backup.example.net/s",
            metadata(body = "#skipi-fallback-url: https://backup.example.net/s\nvless://u@h:443#A").fallbackUrl,
        )
        assertNull(metadata().fallbackUrl)
    }

    @Test
    fun onlyAnHttpsFallbackIsTakenAndAnEmptyOneRemovesTheStoredOne() {
        assertNull(metadata(mapOf("skipi-fallback-url" to "http://backup.example.net/s")).fallbackUrl)
        assertNull(metadata(mapOf("skipi-fallback-url" to "not a url")).fallbackUrl)
        assertEquals("", metadata(mapOf("skipi-fallback-url" to "")).fallbackUrl)
    }

    @Test
    fun theNewDomainIsAHostWithAnOptionalPort() {
        assertEquals("example.com", metadata(mapOf("skipi-domain" to " Example.COM ")).domain)
        assertEquals("example.com:8443", metadata(mapOf("skipi-domain" to "example.com:8443")).domain)
        assertEquals("example.com", metadata(mapOf("skipi-domain" to "https://example.com/")).domain)
        assertEquals("new.example.net", metadata(body = "#skipi-domain: new.example.net\nvless://u@h:443#A").domain)
        assertNull(metadata(mapOf("skipi-domain" to "example.com/path")).domain)
        assertNull(metadata(mapOf("skipi-domain" to "user@example.com")).domain)
        assertNull(metadata(mapOf("skipi-domain" to "exa mple.com")).domain)
        assertNull(metadata(mapOf("skipi-domain" to "example.com:99999")).domain)
        assertNull(metadata().domain)
    }

    @Test
    fun aSubscriptionOnANewDomainKeepsItsSchemePathQueryAndPort() {
        assertEquals(
            "https://example.com/sub.txt",
            subscriptionUrlOnDomain("https://sub.example.com/sub.txt", "example.com"),
        )
        assertEquals(
            "https://example.com:2096/sub/abc?flag=1#x",
            subscriptionUrlOnDomain("https://sub.example.com:2096/sub/abc?flag=1#x", "example.com"),
        )
        assertEquals(
            "https://new.example.net:443/sub/abc",
            subscriptionUrlOnDomain("https://sub.example.com:2096/sub/abc", "new.example.net:443"),
        )
        assertEquals("http://example.com/s", subscriptionUrlOnDomain("http://old.example.com/s", "example.com"))
        assertEquals("https://example.com", subscriptionUrlOnDomain("https://old.example.com", "example.com"))
    }

    @Test
    fun theSameDomainOrABrokenUrlMovesNothing() {
        assertNull(subscriptionUrlOnDomain("https://Example.com/sub.txt", "example.com"))
        assertNull(subscriptionUrlOnDomain("https://example.com:2096/s", "example.com"))
        assertNull(subscriptionUrlOnDomain("not a url", "example.com"))
    }
}

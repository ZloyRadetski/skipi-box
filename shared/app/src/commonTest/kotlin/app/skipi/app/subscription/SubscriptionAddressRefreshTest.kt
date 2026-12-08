// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.subscription

import app.skipi.app.model.SubscriptionRecord
import features.proxy.server.model.VLESS
import features.proxy.server.usecase.EmptyProxyServerImportResult
import features.proxy.server.usecase.ProxyServerImportResult
import features.proxy.server.usecase.ProxyServerPayloadParser
import features.subscription.SubscriptionFetchResponse
import features.subscription.SubscriptionMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SubscriptionAddressRefreshTest {
    private val primaryUrl = "https://sub.example.com/list?token=abc"
    private val backupUrl = "https://backup.example.net/list"

    /** A body "servers:<name>" holds one server called <name>; any other body holds none. */
    private val parser: ProxyServerPayloadParser = { text, _ ->
        if (text.startsWith("servers:")) {
            ProxyServerImportResult(1, listOf(VLESS(remarks = text.removePrefix("servers:"), id = "id", server = "h", port = "443")))
        } else {
            EmptyProxyServerImportResult
        }
    }

    private class Calls {
        val root = mutableListOf<String>()
        val automatic = mutableListOf<String>()
    }

    private suspend fun load(
        subscription: SubscriptionRecord,
        calls: Calls = Calls(),
        root: (String) -> SubscriptionFetchResponse,
        automatic: (String) -> SubscriptionFetchResponse = { error("unexpected $it") },
    ) = loadSubscriptionRefresh(
        request = SubscriptionRefreshLoadRequest(subscription, Unit),
        fetchResponse = { url, _, _ -> calls.root += url; root(url) },
        parsers = listOf(parser),
        fetchAutomaticResource = { url, _, _ -> calls.automatic += url; automatic(url) },
    )

    @Test
    fun whenTheSubscriptionsOwnAddressFailsItsFallbackIsFetchedAndTheAddressStays() = runTest {
        val calls = Calls()
        val loaded = load(
            subscription(fallbackUrl = backupUrl),
            calls,
            root = { throw IllegalStateException("HTTP 502") },
            automatic = { SubscriptionFetchResponse(body = "servers:backup") },
        )

        assertEquals(listOf(primaryUrl), calls.root)
        assertEquals(listOf(backupUrl), calls.automatic)
        assertEquals("backup", (loaded.servers.single() as VLESS).remarks)
        assertNull(loaded.metadata.movedToUrl)
    }

    @Test
    fun anAnswerWithoutServersAlsoFallsBack() = runTest {
        val loaded = load(
            subscription(fallbackUrl = backupUrl),
            root = { SubscriptionFetchResponse(body = "<html>blocked</html>") },
            automatic = { SubscriptionFetchResponse(body = "servers:backup") },
        )

        assertEquals("backup", (loaded.servers.single() as VLESS).remarks)
    }

    @Test
    fun withoutAFallbackOrWhenItFailsTooTheOwnAddresssErrorIsReported() = runTest {
        val alone = assertFailsWith<IllegalStateException> {
            load(subscription(), root = { throw IllegalStateException("HTTP 502") })
        }
        val both = assertFailsWith<IllegalStateException> {
            load(
                subscription(fallbackUrl = backupUrl),
                root = { throw IllegalStateException("HTTP 502") },
                automatic = { throw IllegalStateException("HTTP 404") },
            )
        }

        assertEquals("HTTP 502", alone.message)
        assertEquals("HTTP 502", both.message)
    }

    @Test
    fun aCancelledRefreshDoesNotTryTheFallback() = runTest {
        val calls = Calls()
        assertFailsWith<CancellationException> {
            load(subscription(fallbackUrl = backupUrl), calls, root = { throw CancellationException("stop") })
        }
        assertEquals(emptyList(), calls.automatic)
    }

    @Test
    fun aNewDomainIsFetchedAtOnceAndTheSubscriptionMovesThereWhenItAnswers() = runTest {
        val calls = Calls()
        val loaded = load(
            subscription(),
            calls,
            root = { SubscriptionFetchResponse(body = "servers:old", headers = mapOf("skipi-domain" to "example.com")) },
            automatic = { SubscriptionFetchResponse(body = "servers:new") },
        )

        assertEquals(listOf("https://example.com/list?token=abc"), calls.automatic)
        assertEquals("new", (loaded.servers.single() as VLESS).remarks)
        assertEquals("https://example.com/list?token=abc", loaded.metadata.movedToUrl)
        assertEquals(
            "https://example.com/list?token=abc",
            subscription().withRefreshedMetadata(loaded.metadata, refreshedAtMillis = 1L).url,
        )
    }

    @Test
    fun whenTheNewDomainFailsOrHasNoServersTheSubscriptionStaysWhereItIs() = runTest {
        val oldAnswer = SubscriptionFetchResponse(body = "servers:old", headers = mapOf("skipi-domain" to "example.com"))
        val failed = load(subscription(), root = { oldAnswer }, automatic = { throw IllegalStateException("no route") })
        val empty = load(subscription(), root = { oldAnswer }, automatic = { SubscriptionFetchResponse(body = "") })

        for (loaded in listOf(failed, empty)) {
            assertEquals("old", (loaded.servers.single() as VLESS).remarks)
            assertNull(loaded.metadata.movedToUrl)
            assertEquals(primaryUrl, subscription().withRefreshedMetadata(loaded.metadata, 1L).url)
        }
    }

    @Test
    fun theFallbackIsStoredFromTheAnswerAndAnEmptyLineRemovesIt() {
        val stored = subscription(fallbackUrl = backupUrl)

        assertEquals(backupUrl, stored.withRefreshedMetadata(SubscriptionMetadata(), 1L).metadata?.fallbackUrl)
        assertEquals(
            "https://other.example/s",
            stored.withRefreshedMetadata(SubscriptionMetadata(fallbackUrl = "https://other.example/s"), 1L).metadata?.fallbackUrl,
        )
        assertEquals("", stored.withRefreshedMetadata(SubscriptionMetadata(fallbackUrl = ""), 1L).metadata?.fallbackUrl)
    }

    private fun subscription(fallbackUrl: String? = null) = SubscriptionRecord(
        id = 4,
        title = "Plan",
        url = primaryUrl,
        userAgent = "Skipi/1",
        updateInterval = "6",
        hwid = "",
        ageSecretKey = "",
        updateViaProxy = false,
        autoOverrideRules = true,
        enabled = true,
        builtIn = false,
        metadata = fallbackUrl?.let { SubscriptionMetadata(fallbackUrl = it) },
        lastUpdatedAtMillis = null,
        notifyOnExpiry = false,
        customExpiryReminders = null,
    )
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.proxy.server.usecase.ProxyServerProviderUrlFetcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** CRIT-01: one import fetches a bounded number of provider URLs, each of them once. */
class DesktopMihomoProviderFetchLimitTest {
    private fun providers(urls: List<String>): String = buildString {
        appendLine("proxy-providers:")
        urls.forEachIndexed { index, url ->
            appendLine("  p${index + 1}:")
            appendLine("    type: http")
            appendLine("    url: \"$url\"")
        }
    }

    @Test
    fun fiftyProvidersAreCutAtTheFetchLimitAndTheSkippedOnesSayWhy() = runBlocking<Unit> {
        val fetched = mutableListOf<String>()

        val result = DesktopMihomoPayloadImporter.importWithProviderFetcher(
            text = providers((1..50).map { "https://example.com/provider-$it.yaml" }),
            providerUrlFetcher = ProxyServerProviderUrlFetcher { url -> fetched += url; "proxies: []" },
        )

        assertEquals(16, fetched.size, "one import may fetch at most 16 provider URLs")
        assertTrue(
            "Provider 'p17' skipped: provider fetch limit reached." in result.diagnostics,
            result.diagnostics.joinToString("\n"),
        )
    }

    @Test
    fun siblingProvidersWithTheSameUrlAreFetchedOnce() = runBlocking<Unit> {
        val fetched = mutableListOf<String>()

        DesktopMihomoPayloadImporter.importWithProviderFetcher(
            text = providers(List(5) { "https://example.com/same.yaml" }),
            providerUrlFetcher = ProxyServerProviderUrlFetcher { url -> fetched += url; "proxies: []" },
        )

        assertEquals(listOf("https://example.com/same.yaml"), fetched)
    }
}

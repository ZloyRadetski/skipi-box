// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import features.proxy.server.usecase.ProxyServerImportContext
import features.proxy.server.usecase.ProxyServerImportResult
import features.proxy.server.usecase.ProxyServerImportSource
import features.proxy.server.usecase.ProxyServerPayloadParser
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals

class MihomoProviderFetchBudgetTest {
    @Test
    fun oneImportFetchesAtMostSixteenProvidersAndReportsTheRest() {
        val fetchedUrls = mutableListOf<String>()
        val diagnostics = mutableListOf<MihomoYamlImportDiagnostic>()
        val parser = budgetParser(
            trees = mapOf("root" to providersDocument((1..20).map { "p$it" })),
            diagnostics = diagnostics,
        )

        val result = runImport { parser("root", fetchingContext(fetchedUrls)) }

        assertEquals((1..16).map { providerUrl("p$it") }, fetchedUrls)
        assertEquals(
            (17..20).map { "p$it" to MihomoProviderSkipReason.FetchLimitReached },
            diagnostics.filterIsInstance<MihomoYamlImportDiagnostic.ProviderSkipped>()
                .map { it.providerName to it.reason },
        )
        // Every provider, over the limit or not, still falls back to its inline payload here.
        assertEquals((1..20).map { "Inline p$it" }, result.servers.map { it.getInfo().remarks })
    }

    @Test
    fun nestedProvidersShareTheSameImportBudget() {
        val fetchedUrls = mutableListOf<String>()
        val parents = (1..4).map { "p$it" }
        val trees = buildMap {
            put("root", providersDocument(parents))
            parents.forEach { parent ->
                put(providerUrl(parent), providersDocument((1..8).map { "$parent-c$it" }))
            }
        }
        val parser = budgetParser(trees = trees)

        runImport { parser("root", fetchingContext(fetchedUrls)) }

        assertEquals(16, fetchedUrls.size)
    }

    @Test
    fun aSecondImportStartsWithAFreshBudgetAndVisitedSet() {
        val fetchedUrls = mutableListOf<String>()
        val parser = budgetParser(trees = mapOf("root" to providersDocument((1..16).map { "p$it" })))

        runImport { parser("root", fetchingContext(fetchedUrls)) }
        runImport { parser("root", fetchingContext(fetchedUrls)) }

        assertEquals(32, fetchedUrls.size)
    }

    private fun fetchingContext(fetchedUrls: MutableList<String>) = ProxyServerImportContext(
        source = ProxyServerImportSource.SubscriptionUrl,
        providerUrlFetcher = { url ->
            fetchedUrls += url
            url
        },
    )

    /** The fetched body is the URL itself; URLs without a tree import nothing. */
    private fun budgetParser(
        trees: Map<String, Any?>,
        diagnostics: MutableList<MihomoYamlImportDiagnostic> = mutableListOf(),
    ): ProxyServerPayloadParser {
        lateinit var parser: ProxyServerPayloadParser
        val child: ProxyServerPayloadParser = { text, context ->
            if (text in trees) {
                parser(text, context)
            } else {
                ProxyServerImportResult(urlCount = 1, servers = emptyList())
            }
        }
        parser = mihomoYamlPayloadParser(
            loadYamlTree = { trees[it] },
            normalizeProviderUrl = { it },
            parseProviderPayload = { text, parent, url ->
                importProxyServersFromProviderPayload(text, parent, url, listOf(child))
            },
            diagnosticSink = { diagnostics += it },
        )
        return parser
    }
}

private fun providerUrl(name: String) = "https://provider.example.com/$name.yaml"

private fun providersDocument(names: List<String>): Map<String, Any?> = mapOf(
    "proxy-providers" to names.associateWith { name ->
        mapOf(
            "type" to "http",
            "url" to providerUrl(name),
            "payload" to listOf(
                mapOf("name" to "Inline $name", "type" to "socks", "server" to "inline.example.com", "port" to "1080"),
            ),
        )
    },
)

private fun <T> runImport(block: suspend () -> T): T {
    var completed: Result<T>? = null
    block.startCoroutine(
        object : Continuation<T> {
            override val context = EmptyCoroutineContext

            override fun resumeWith(result: Result<T>) {
                completed = result
            }
        },
    )
    return checkNotNull(completed) { "Test operation suspended unexpectedly" }.getOrThrow()
}

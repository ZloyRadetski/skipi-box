// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.proxy

import features.proxy.server.usecase.ProxyServerImportContext
import features.proxy.server.usecase.ProxyServerImportSource
import features.proxy.server.usecase.ProxyServerProviderUrlFetcher
import features.proxy.server.usecase.importer.CustomXrayConfigImportResult
import features.proxy.server.usecase.importer.MihomoYamlImportDiagnostic
import features.proxy.server.usecase.importer.ProxyServerUrlImportFailure
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The one parser chain Android and Desktop import with; each host only listens to what was left out. */
class JvmProxyServerImportPipelineTest {
    private class Recorder : ProxyServerImportListener {
        var mihomoDocuments = 0
        val mihomo = mutableListOf<MihomoYamlImportDiagnostic>()
        val badLinks = mutableListOf<String>()
        var rejectedJson = 0
        var badWireguard = 0

        override fun onMihomoDocument() {
            mihomoDocuments++
        }

        override fun onMihomoDiagnostic(diagnostic: MihomoYamlImportDiagnostic) {
            mihomo += diagnostic
        }

        override fun onRejectedCustomJson(context: ProxyServerImportContext, result: CustomXrayConfigImportResult.Imported) {
            rejectedJson += result.rejectedConfigCount
        }

        override fun onInvalidWireguard(context: ProxyServerImportContext, error: Throwable) {
            badWireguard++
        }

        override fun onUrlFailure(context: ProxyServerImportContext, failure: ProxyServerUrlImportFailure) {
            badLinks += failure.url
        }
    }

    private val recorder = Recorder()
    private val link = "trojan://secret@one.example.com:443#One"
    private val providerDocument = """
        proxy-providers:
          remote:
            type: http
            url: https://provider.example.com/list
    """.trimIndent()

    private fun clipboard(fetched: MutableList<String> = mutableListOf()) = ProxyServerImportContext(
        source = ProxyServerImportSource.Clipboard,
        providerUrlFetcher = ProxyServerProviderUrlFetcher { url ->
            fetched += url
            link
        },
    )

    @Test
    fun linksAreImportedAndABadOneIsReported() = runTest {
        val result = JvmProxyServerImportPipeline(recorder).import("$link\ntrojan://", clipboard())

        assertEquals(1, result.servers.size)
        assertEquals(listOf("trojan://"), recorder.badLinks)
        assertEquals(0, recorder.mihomoDocuments)
    }

    @Test
    fun aMihomoDocumentIsAnnouncedAndItsRejectedNodesAreReported() = runTest {
        val document = """
            proxies:
              - {name: Good, type: trojan, server: one.example.com, port: 443, password: secret}
              - {name: Odd, type: unknown-type, server: two.example.com, port: 443}
        """.trimIndent()

        val result = JvmProxyServerImportPipeline(recorder).import(document, clipboard())

        assertEquals(1, result.servers.size)
        assertEquals(1, recorder.mihomoDocuments)
        assertEquals(1, recorder.mihomo.filterIsInstance<MihomoYamlImportDiagnostic.NodeRejected>().size)
    }

    @Test
    fun aProviderIsFetchedThroughTheHostAndParsedByTheSameChain() = runTest {
        val fetched = mutableListOf<String>()

        val result = JvmProxyServerImportPipeline(recorder).import(providerDocument, clipboard(fetched))

        assertEquals(listOf("https://provider.example.com/list"), fetched)
        assertEquals(1, result.servers.size)
    }

    @Test
    fun theDepthLimitStopsAProviderBody() = runTest {
        val result = JvmProxyServerImportPipeline(recorder, maxProviderDepth = 0).import(providerDocument, clipboard())

        assertTrue(result.servers.isEmpty())
    }

    @Test
    fun anInvalidWireguardDocumentAndARejectedJsonConfigAreReported() = runTest {
        val pipeline = JvmProxyServerImportPipeline(recorder)

        pipeline.import("[Interface]\nPrivateKey = x\n[Peer]\n", clipboard())
        pipeline.import("""[{"outbounds":[{"tag":"proxy","protocol":"vless"}]},{"outbounds":[]}]""", clipboard())

        assertEquals(1, recorder.badWireguard)
        assertEquals(1, recorder.rejectedJson)
    }
}

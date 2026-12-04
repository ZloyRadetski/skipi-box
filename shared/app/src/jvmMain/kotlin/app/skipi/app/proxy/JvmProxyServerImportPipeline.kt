// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.proxy

import app.skipi.yaml.loadMihomoYamlDocument
import app.skipi.yaml.mihomoProviderUrlLogHost
import app.skipi.yaml.normalizeMihomoProviderUrl
import features.proxy.server.usecase.ProxyServerImportContext
import features.proxy.server.usecase.ProxyServerImportResult
import features.proxy.server.usecase.ProxyServerPayloadParser
import features.proxy.server.usecase.importer.CustomXrayConfigImportResult
import features.proxy.server.usecase.importer.DefaultMihomoProviderMaxDepth
import features.proxy.server.usecase.importer.MihomoYamlImportDiagnostic
import features.proxy.server.usecase.importer.ProxyServerUrlImportFailure
import features.proxy.server.usecase.importer.importProxyServerPayloadText
import features.proxy.server.usecase.importer.importProxyServersFromProviderPayload
import features.proxy.server.usecase.importer.mihomoYamlPayloadParser
import features.proxy.server.usecase.importer.parseProxyServerPayloads
import features.proxy.server.usecase.importer.standardProxyServerPayloadParsers

/** What a host learns while a payload is parsed, to log it or to show it. */
interface ProxyServerImportListener {
    /** A payload was recognized as a Mihomo/Clash YAML document with proxy entries. */
    fun onMihomoDocument() {}

    fun onMihomoDiagnostic(diagnostic: MihomoYamlImportDiagnostic) {}

    fun onRejectedCustomJson(context: ProxyServerImportContext, result: CustomXrayConfigImportResult.Imported) {}

    fun onInvalidWireguard(context: ProxyServerImportContext, error: Throwable) {}

    fun onUrlFailure(context: ProxyServerImportContext, failure: ProxyServerUrlImportFailure) {}
}

/**
 * The ordered parser chain of both hosts: custom Xray JSON, Mihomo YAML with its providers, WireGuard and proxy
 * links. Providers are fetched through the fetcher carried by the import context.
 */
class JvmProxyServerImportPipeline(
    private val listener: ProxyServerImportListener,
    private val maxProviderDepth: Int = DefaultMihomoProviderMaxDepth,
) {
    private val mihomoParser: ProxyServerPayloadParser = mihomoYamlPayloadParser(
        loadYamlTree = ::loadMihomoYamlDocument,
        normalizeProviderUrl = ::normalizeMihomoProviderUrl,
        parseProviderPayload = ::importProviderPayload,
        providerLogHost = ::mihomoProviderUrlLogHost,
        diagnosticSink = listener::onMihomoDiagnostic,
    )

    private val parsers: List<ProxyServerPayloadParser> = standardProxyServerPayloadParsers(
        mihomoYamlParser = ::parseMihomoYaml,
        onRejectedCustomJson = listener::onRejectedCustomJson,
        onInvalidWireguard = listener::onInvalidWireguard,
        onUrlFailure = listener::onUrlFailure,
    )

    suspend fun import(text: String, context: ProxyServerImportContext): ProxyServerImportResult =
        importProxyServerPayloadText(text, context, parsers)

    /** For payload variants the caller has already decoded. */
    suspend fun importPayloads(payloads: List<String>, context: ProxyServerImportContext): ProxyServerImportResult =
        parseProxyServerPayloads(payloads, context, parsers)

    suspend fun importProviderPayload(
        text: String,
        parentContext: ProxyServerImportContext,
        providerUrl: String,
    ): ProxyServerImportResult = importProxyServersFromProviderPayload(
        text = text,
        parentContext = parentContext,
        providerUrl = providerUrl,
        parsers = parsers,
        maxProviderDepth = maxProviderDepth,
    )

    suspend fun parseMihomoYaml(text: String, context: ProxyServerImportContext): ProxyServerImportResult =
        mihomoParser(text, context).also { result ->
            if (result.urlCount > 0) listener.onMihomoDocument()
        }
}

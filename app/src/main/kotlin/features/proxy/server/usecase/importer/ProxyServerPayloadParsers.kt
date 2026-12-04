// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import app.skipi.app.proxy.JvmProxyServerImportPipeline
import features.proxy.server.usecase.ProxyServerImportContext
import features.proxy.server.usecase.ProxyServerImportResult

/** Android parses with the shared pipeline and logs what it leaves out. */
private val AndroidProxyServerImportPipeline = JvmProxyServerImportPipeline(AndroidProxyServerImportLogger)

suspend fun parseProxyServersFromPayloads(
    payloads: List<String>,
    context: ProxyServerImportContext,
): ProxyServerImportResult = AndroidProxyServerImportPipeline.importPayloads(payloads, context)

suspend fun importProxyServersFromPayloadText(
    text: String,
    context: ProxyServerImportContext,
): ProxyServerImportResult = AndroidProxyServerImportPipeline.import(text, context)

suspend fun parseProxyServersFromMihomoProviderText(
    text: String,
    parentContext: ProxyServerImportContext,
    providerUrl: String,
): ProxyServerImportResult = AndroidProxyServerImportPipeline.importProviderPayload(text, parentContext, providerUrl)

/** Keeps the direct test seam of the Mihomo YAML parser. */
suspend fun parseProxyServersFromMihomoYamlConfig(
    text: String,
    context: ProxyServerImportContext,
): ProxyServerImportResult = AndroidProxyServerImportPipeline.parseMihomoYaml(text, context)

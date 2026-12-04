// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase.importer

import app.skipi.app.proxy.ProxyServerImportListener
import features.logs.AppLog
import features.proxy.server.usecase.ProxyServerImportContext

private const val LogTag = "ProxyServerMihomoYamlImport"

/** Writes what an import leaves out to the application log. */
internal object AndroidProxyServerImportLogger : ProxyServerImportListener {
    override fun onMihomoDiagnostic(diagnostic: MihomoYamlImportDiagnostic) {
        logMihomoYamlImportDiagnostic(diagnostic)
    }

    override fun onRejectedCustomJson(context: ProxyServerImportContext, result: CustomXrayConfigImportResult.Imported) {
        AppLog.warn(
            "ProxyServerJsonImport",
            "Imported ${result.servers.size} ${context.source.logName} custom JSON configs, " +
                "skipped ${result.rejectedConfigCount}/${result.configCount} failed configs",
        )
    }

    override fun onInvalidWireguard(context: ProxyServerImportContext, error: Throwable) {
        AppLog.warn("WireguardConfImport", "Failed to parse WireGuard / AmneziaWG conf", error)
    }

    override fun onUrlFailure(context: ProxyServerImportContext, failure: ProxyServerUrlImportFailure) {
        val protocol = failure.url.substringBefore("://", missingDelimiterValue = "").ifBlank { "<blank>" }
        AppLog.warn(
            "ProxyServerImport",
            "Failed to import proxy server URL source=${context.source.logName} " +
                "index=${failure.index} protocol=$protocol length=${failure.url.length}",
            failure.error,
        )
    }
}

private fun logMihomoYamlImportDiagnostic(diagnostic: MihomoYamlImportDiagnostic) {
    when (diagnostic) {
        is MihomoYamlImportDiagnostic.YamlLoadFailed -> {
            AppLog.warn(
                LogTag,
                "Failed to parse ${diagnostic.source.logName} as mihomo YAML",
                diagnostic.error,
            )
        }

        is MihomoYamlImportDiagnostic.NodeRejected -> {
            val failure = diagnostic.failure
            AppLog.warn(
                LogTag,
                skippedMessage(
                    diagnostic.source,
                    failure.index,
                    failure.name,
                    failure.type,
                    failure.reason,
                ),
                failure.error?.takeUnless { it is UnsupportedMihomoProxyException },
            )
        }

        is MihomoYamlImportDiagnostic.ProviderSkipped -> {
            when (diagnostic.reason) {
                MihomoProviderSkipReason.InvalidUrl ->
                    AppLog.warn(
                        LogTag,
                        "Skipped mihomo proxy-provider name=${diagnostic.providerName} reason=invalid provider URL",
                    )

                MihomoProviderSkipReason.RecursiveUrl ->
                    AppLog.warn(
                        LogTag,
                        "Skipped mihomo proxy-provider name=${diagnostic.providerName} reason=recursive provider URL",
                    )

                MihomoProviderSkipReason.FetcherUnavailable ->
                    AppLog.warn(
                        LogTag,
                        "Skipped mihomo proxy-provider name=${diagnostic.providerName} " +
                            "reason=provider URL fetcher unavailable",
                    )

                MihomoProviderSkipReason.FetchLimitReached ->
                    AppLog.warn(
                        LogTag,
                        "Provider '${diagnostic.providerName}' skipped: provider fetch limit reached.",
                    )

                MihomoProviderSkipReason.FetchFailed ->
                    AppLog.warn(
                        LogTag,
                        "Failed to fetch mihomo proxy-provider name=${diagnostic.providerName} " +
                            "urlHost=${diagnostic.providerHost ?: "<unknown>"}",
                        diagnostic.error,
                    )
            }
        }

        is MihomoYamlImportDiagnostic.Summary -> {
            AppLog.warn(
                LogTag,
                "Imported ${diagnostic.serverCount} ${diagnostic.source.logName} mihomo YAML Proxy Servers, " +
                    "skipped ${diagnostic.rejectedCount}/${diagnostic.urlCount} unsupported or invalid Proxy Servers",
            )
        }
    }
}

private fun skippedMessage(
    source: features.proxy.server.usecase.ProxyServerImportSource,
    index: Int,
    name: String,
    type: String,
    reason: String,
): String {
    return "Skipped mihomo YAML Proxy Server source=${source.logName} index=$index " +
        "type=${type.ifBlank { "<blank>" }} name=${name.ifBlank { "<blank>" }} reason=$reason"
}

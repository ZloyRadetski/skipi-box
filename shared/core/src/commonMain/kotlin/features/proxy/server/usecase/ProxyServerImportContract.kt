// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.usecase

import features.proxy.server.model.ProxyServer
import features.subscription.SubscriptionSection

/** Portable result of recognizing proxy server entries in one import payload. */
data class ProxyServerImportResult(
    val urlCount: Int,
    val servers: List<ProxyServer<*>>,
    /** Sections the payload itself describes (Mihomo `proxy-groups`); null when it describes none. */
    val sections: List<SubscriptionSection>? = null,
)

/** Identifies the trust and decoding policy for an incoming proxy payload. */
enum class ProxyServerImportSource(
    val logName: String,
    val decodeBase64: Boolean,
) {
    Clipboard(logName = "clipboard", decodeBase64 = false),
    File(logName = "file", decodeBase64 = true),
    QrCode(logName = "qr_code", decodeBase64 = false),
    SubscriptionUrl(logName = "subscription_url", decodeBase64 = true),
    MihomoProxyProviderUrl(logName = "mihomo_proxy_provider_url", decodeBase64 = true),
}

/** Platform-owned network boundary for a referenced Mihomo proxy-provider. */
fun interface ProxyServerProviderUrlFetcher {
    suspend fun fetch(url: String): String
}

/** How many provider URLs one import may fetch, nested providers included. */
const val DefaultMihomoProviderMaxFetches = 16

/**
 * Provider fetches spent by one import. Every context copied from the same root shares it, so sibling and
 * nested providers draw from one limit and no URL is fetched twice.
 */
class ProxyServerProviderFetchBudget(
    val maxProviderFetches: Int = DefaultMihomoProviderMaxFetches,
) {
    val visitedProviderUrls: MutableSet<String> = mutableSetOf()

    val isExhausted: Boolean
        get() = visitedProviderUrls.size >= maxProviderFetches
}

/** Mutable traversal state that is carried through nested provider payloads. */
data class ProxyServerImportContext(
    val source: ProxyServerImportSource,
    val providerUrlFetcher: ProxyServerProviderUrlFetcher? = null,
    val providerDepth: Int = 0,
    val fetchedProviderUrls: Set<String> = emptySet(),
    /** Create a new context for every import; a reused one keeps its spent budget. */
    val providerFetchBudget: ProxyServerProviderFetchBudget = ProxyServerProviderFetchBudget(),
)

/** One platform or format-specific parser in a portable import pipeline. */
typealias ProxyServerPayloadParser = suspend (String, ProxyServerImportContext) -> ProxyServerImportResult

/** Result for a payload that no parser recognized. */
val EmptyProxyServerImportResult = ProxyServerImportResult(
    urlCount = 0,
    servers = emptyList(),
)

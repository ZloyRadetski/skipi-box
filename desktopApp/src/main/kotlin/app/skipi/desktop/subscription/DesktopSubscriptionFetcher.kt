// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.resources.Res
import app.skipi.ui.resources.desktop_subscription_provider_failed
import app.skipi.ui.resources.desktop_subscription_provider_unnamed
import engine.network.AutomaticSubscriptionResourceUrlGuard
import engine.network.SocksProxyEndpoint
import engine.network.SubscriptionHttpRequest
import engine.network.SubscriptionHttpTransport
import engine.network.defaultSubscriptionConnection
import engine.network.withAuthenticator
import features.subscription.DefaultSubscriptionUserAgent
import features.config.isSingleHttpUrl
import features.config.resolveSkipiConfigPayload
import features.proxy.server.usecase.ProxyServerProviderUrlFetcher
import features.subscription.KageSubscriptionAgeCrypto
import features.subscription.SubscriptionAgeCrypto
import features.subscription.SubscriptionAgePolicy
import features.subscription.SubscriptionFetchResponse
import features.subscription.SubscriptionFetchPolicy
import features.subscription.SubscriptionMetadata
import features.subscription.SubscriptionServerImportResult
import features.subscription.subscriptionMetadata
import features.subscription.withDocumentSections
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URL
import java.time.Duration
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Transport settings shared by the root, provider, and embedded-config requests in one refresh. */
internal data class DesktopSubscriptionRefreshFetchOptions(
    val timeout: Duration,
    val proxy: DesktopSubscriptionSocksProxy?,
    val deviceHeaders: Map<String, String>,
    val ageSecretKey: String,
    val fallbackUserAgent: String,
)

/** Applies Desktop's configured legacy User-Agent fallback without changing request identity. */
internal suspend fun DesktopSubscriptionFetcher.fetchSubscriptionRefreshResponse(
    url: String,
    storedUserAgent: String,
    options: DesktopSubscriptionRefreshFetchOptions,
    automaticResourceUrl: Boolean = false,
): SubscriptionFetchResponse = withContext(Dispatchers.IO) {
    fetchResponse(
        url = url,
        userAgent = storedUserAgent.trim().ifBlank { options.fallbackUserAgent },
        timeout = options.timeout,
        proxy = options.proxy,
        deviceHeaders = options.deviceHeaders,
        ageSecretKey = options.ageSecretKey,
        automaticResourceUrl = automaticResourceUrl,
    )
}

/** Desktop HTTP adapter for subscriptions. Parsing and validation stay in the shared core. */
class DesktopSubscriptionFetcher(
    private val maxResponseBytes: Int = MaxDesktopSubscriptionResponseBytes,
    /**
     * Optional test seam for opening HTTP connections, e.g. through a local SOCKS proxy.
     */
    private val urlConnectionFactory: (URL, Proxy?) -> HttpURLConnection = ::defaultSubscriptionConnection,
    private val ageCrypto: SubscriptionAgeCrypto = KageSubscriptionAgeCrypto,
) {
    private val transport = SubscriptionHttpTransport(urlConnectionFactory)

    init {
        require(maxResponseBytes > 0) { "Subscription response limit must be positive" }
    }

    fun fetchAndImport(
        url: String,
        userAgent: String = DefaultSubscriptionUserAgent,
        timeout: Duration = DefaultRequestTimeout,
        proxy: DesktopSubscriptionSocksProxy? = null,
        deviceHeaders: Map<String, String> = emptyMap(),
        ageSecretKey: String = "",
    ): DesktopSubscriptionUpdate {
        val response = fetchResponse(
            url = url,
            userAgent = userAgent,
            timeout = timeout,
            proxy = proxy,
            deviceHeaders = deviceHeaders,
            ageSecretKey = ageSecretKey,
        )
        val imported = importMihomoOrStandardPayload(
            rootPayload = response.body,
            userAgent = userAgent,
            timeout = timeout,
            proxy = proxy,
            deviceHeaders = deviceHeaders,
        )
        return DesktopSubscriptionUpdate(
            response = response,
            importResult = imported.result,
            metadata = response.subscriptionMetadata().withDocumentSections(imported.result.sections),
            importDiagnostics = imported.diagnostics,
        )
    }

    fun fetch(
        url: String,
        userAgent: String = DefaultSubscriptionUserAgent,
        timeout: Duration = DefaultRequestTimeout,
        proxy: DesktopSubscriptionSocksProxy? = null,
        deviceHeaders: Map<String, String> = emptyMap(),
        ageSecretKey: String = "",
    ): SubscriptionFetchResponse = fetchResponse(
        url = url,
        userAgent = userAgent,
        timeout = timeout,
        proxy = proxy,
        deviceHeaders = deviceHeaders,
        ageSecretKey = ageSecretKey,
    )

    /** Fetches one direct subscription response with the shared Android request/decryption policy. */
    fun fetchResponse(
        url: String,
        userAgent: String = DefaultSubscriptionUserAgent,
        timeout: Duration = DefaultRequestTimeout,
        proxy: DesktopSubscriptionSocksProxy? = null,
        deviceHeaders: Map<String, String> = emptyMap(),
        ageSecretKey: String = "",
        /** Marks a URL a downloaded subscription named: refused when it or a redirect hop is a private address. */
        automaticResourceUrl: Boolean = false,
    ): SubscriptionFetchResponse = fetchResponseInternal(
        url = url,
        userAgent = userAgent,
        timeout = timeout,
        automaticResource = false,
        proxy = proxy,
        deviceHeaders = deviceHeaders,
        ageSecretKey = ageSecretKey,
        urlGuard = AutomaticSubscriptionResourceUrlGuard.takeIf { automaticResourceUrl },
    )

    /**
     * Resolves an optional routing profile advertised by a subscription.
     * Failure is intentionally surfaced to the caller but must not invalidate
     * a successfully imported proxy list, matching Android's nonfatal policy.
     */
    fun resolveEmbeddedConfig(
        metadata: SubscriptionMetadata,
        userAgent: String = DefaultSubscriptionUserAgent,
        timeout: Duration = DefaultRequestTimeout,
        proxy: DesktopSubscriptionSocksProxy? = null,
        deviceHeaders: Map<String, String> = emptyMap(),
    ): DesktopResolvedEmbeddedConfig? {
        val embedded = metadata.embeddedConfig ?: return null
        // A link payload may hold the address percent-encoded or in Base64 rather than the document.
        val inline = if (embedded.isUrl) null else embedded.payload.resolveSkipiConfigPayload()
        val url = if (embedded.isUrl) embedded.payload.trim() else inline?.takeIf(String::isSingleHttpUrl)
        val content = if (url != null) {
            fetchAutomaticResource(
                url = url,
                userAgent = userAgent,
                timeout = timeout,
                proxy = proxy,
                deviceHeaders = deviceHeaders,
            ).body
        } else {
            inline.orEmpty()
        }.trim()
        return content.takeIf(String::isNotEmpty)?.let { resolved ->
            DesktopResolvedEmbeddedConfig(
                content = resolved,
                sourceUrl = url.orEmpty(),
                activate = embedded.activate,
            )
        }
    }

    /**
     * Fetches HTTP provider bodies as the shared importer encounters them. URLs
     * come from the downloaded document; shared traversal stops ancestor cycles
     * and limits recursive depth, while the host fetch path checks automatic
     * resource URLs and redirect hops.
     */
    private fun importMihomoOrStandardPayload(
        rootPayload: String,
        userAgent: String,
        timeout: Duration,
        proxy: DesktopSubscriptionSocksProxy?,
        deviceHeaders: Map<String, String> = emptyMap(),
    ): DesktopFetchedSubscriptionImport = runBlocking {
        val imported = DesktopMihomoPayloadImporter.importWithProviderFetcher(
            text = rootPayload,
            providerUrlFetcher = ProxyServerProviderUrlFetcher { providerUrl ->
                fetchAutomaticResource(
                    url = providerUrl,
                    userAgent = userAgent,
                    timeout = timeout,
                    proxy = proxy,
                    deviceHeaders = deviceHeaders,
                ).body
            },
            onProviderFetchFailureMessage = { providerName ->
                desktopText(
                    Res.string.desktop_subscription_provider_failed,
                    providerName.ifBlank { desktopText(Res.string.desktop_subscription_provider_unnamed) },
                )
            },
        )
        DesktopFetchedSubscriptionImport(
            result = SubscriptionServerImportResult(
                urlCount = imported.proxyEntryCount,
                servers = imported.servers,
                rejectedUrlCount = imported.rejectedProxyCount,
                sections = imported.sections,
            ),
            diagnostics = imported.diagnostics.distinct(),
        )
    }

    /**
     * Fetches a URL that was declared inside an already downloaded subscription.
     * Unlike [fetch], it is not a direct UI action, therefore each redirect hop
     * is rejected when it resolves to loopback, private, link-local or metadata
     * infrastructure.
     */
    internal fun fetchAutomaticResource(
        url: String,
        userAgent: String,
        timeout: Duration,
        proxy: DesktopSubscriptionSocksProxy?,
        deviceHeaders: Map<String, String> = emptyMap(),
    ): SubscriptionFetchResponse = fetchResponseInternal(
        url = url,
        userAgent = userAgent,
        timeout = timeout,
        automaticResource = true,
        proxy = proxy,
        deviceHeaders = deviceHeaders,
    )

    private fun fetchResponseInternal(
        url: String,
        userAgent: String,
        timeout: Duration,
        automaticResource: Boolean,
        proxy: DesktopSubscriptionSocksProxy?,
        deviceHeaders: Map<String, String> = emptyMap(),
        ageSecretKey: String = "",
        urlGuard: ((URI) -> URI)? = null,
    ): SubscriptionFetchResponse {
        val normalizedTimeout = if (automaticResource) {
            timeout
        } else {
            Duration.ofSeconds(
                SubscriptionFetchPolicy.timeoutSeconds(
                    timeout.seconds.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
                ).toLong(),
            )
        }
        val agePublicKey = if (automaticResource) {
            null
        } else {
            SubscriptionAgePolicy.publicKeyHeaderValue(ageSecretKey, ageCrypto)
        }
        val maxRedirects = if (automaticResource) {
            MaxAutomaticResourceRedirects
        } else {
            SubscriptionFetchPolicy.maxRedirects
        }
        val maxBodyBytes = if (automaticResource) maxResponseBytes else MaxDesktopManualSubscriptionResponseBytes
        val response = transport.fetch(
            SubscriptionHttpRequest(
                url = url,
                userAgent = userAgent,
                timeoutMillis = normalizedTimeout.toMillis()
                    .coerceIn(if (automaticResource) 1_000 else 3_000, 600_000).toInt(),
                identityHeaders = deviceHeaders,
                agePublicKey = agePublicKey,
                socksProxy = proxy?.toEndpoint(),
                maxBodyBytes = maxBodyBytes,
                maxRedirects = maxRedirects,
                isRedirectStatus = { it.isRedirect(automaticResource) },
                acceptCompressed = automaticResource,
                urlGuard = urlGuard ?: AutomaticSubscriptionResourceUrlGuard.takeIf { automaticResource },
                responseTooLarge = ::DesktopSubscriptionResponseTooLargeException,
            ),
        )
        return if (automaticResource) {
            response
        } else {
            response.copy(body = SubscriptionAgePolicy.decryptResponseBody(response.body, ageSecretKey, ageCrypto))
        }
    }
}

internal val LocalSubscriptionProxyHosts: Set<String> = setOf(
    "127.0.0.1",
    "localhost",
    "::1",
    "[::1]",
)

/**
 * Loopback SOCKS proxy endpoint used for subscription updates through the active tunnel.
 *
 * This deliberately rejects LAN and remote endpoints: the setting is for SKIPI's own
 * local Xray SOCKS inbound, not a general-purpose proxy configuration.
 */
data class DesktopSubscriptionSocksProxy(
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = "",
) {
    init {
        require(host == host.trim() && host in LocalSubscriptionProxyHosts) {
            "Subscription SOCKS proxy host must be a loopback address"
        }
        require(port in 1..65_535) { "Subscription SOCKS proxy port must be in 1..65535" }
    }


    internal fun toJavaProxy(): Proxy = SocksProxyEndpoint(host, port).toJavaProxy()

    internal fun toEndpoint(): SocksProxyEndpoint = SocksProxyEndpoint(host, port, username, password)
}

internal fun <T> DesktopSubscriptionSocksProxy?.withAuthenticator(block: () -> T): T =
    if (this == null) block() else toEndpoint().withAuthenticator(block)

private fun Int.isRedirect(automaticResource: Boolean): Boolean =
    if (automaticResource) this in HttpRedirectStatusCodes else this in 300..399

class DesktopSubscriptionResponseTooLargeException(
    val maxBytes: Int,
) : IllegalStateException("Subscription response exceeds $maxBytes bytes")

data class DesktopSubscriptionUpdate(
    val response: SubscriptionFetchResponse,
    val importResult: SubscriptionServerImportResult,
    val metadata: SubscriptionMetadata,
    /** Non-fatal YAML/provider diagnostics; an imported group is never erased because of these. */
    val importDiagnostics: List<String> = emptyList(),
)

data class DesktopResolvedEmbeddedConfig(
    val content: String,
    val sourceUrl: String,
    val activate: Boolean,
)


private val DefaultRequestTimeout: Duration = Duration.ofSeconds(SubscriptionFetchPolicy.defaultTimeoutSeconds.toLong())
const val MaxDesktopSubscriptionResponseBytes = 8 * 1024 * 1024
/** Same ceiling as the Android manual fetch (AndroidSubscriptionFetcher.MaxSubscriptionBodyBytes). */
const val MaxDesktopManualSubscriptionResponseBytes = 32 * 1024 * 1024
private const val MaxAutomaticResourceRedirects = 5
private val HttpRedirectStatusCodes = setOf(301, 302, 303, 307, 308)
private data class DesktopFetchedSubscriptionImport(
    val result: SubscriptionServerImportResult,
    val diagnostics: List<String>,
)

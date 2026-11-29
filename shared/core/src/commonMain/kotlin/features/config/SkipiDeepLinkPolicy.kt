// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import features.proxy.server.model.ProxyServer
import features.proxy.server.model.serverHost

/** What must hold before an externally supplied link may change anything. */
enum class DeepLinkGate {
    Allowed,

    /** Adds servers or configs: any web page can send it, so the user must approve. */
    NeedsConfirmation,

    /** Starts or stops the tunnel, or closes the app: only honoured when external control is enabled. */
    NeedsAutomationEnabled,
}

fun SkipiDeepLink.gate(): DeepLinkGate = when (this) {
    is SkipiDeepLink.Subscription,
    is SkipiDeepLink.ManualServer,
    is SkipiDeepLink.TrafficConfig,
    is SkipiDeepLink.Theme,
    -> DeepLinkGate.NeedsConfirmation

    SkipiDeepLink.Connect,
    SkipiDeepLink.Disconnect,
    SkipiDeepLink.Toggle,
    SkipiDeepLink.Close,
    -> DeepLinkGate.NeedsAutomationEnabled

    SkipiDeepLink.Open -> DeepLinkGate.Allowed
}

/** The host a confirmation dialog shows, or an empty string for inline content. */
fun SkipiDeepLink.confirmationTarget(): String = when (this) {
    is SkipiDeepLink.Subscription -> url.hostOrEmpty()
    is SkipiDeepLink.ManualServer -> url.proxyServerHostOrNull() ?: url.hostOrEmpty()
    is SkipiDeepLink.TrafficConfig -> content.takeIf(String::isSingleHttpUrl).orEmpty().hostOrEmpty()
    is SkipiDeepLink.Theme -> theme.name
    else -> ""
}

/** The host of a server link as the importer reads it; legacy Base64 links name it only inside the encoding. */
private fun String.proxyServerHostOrNull(): String? =
    runCatching { ProxyServer.parse(this).serverHost() }.getOrNull()?.takeIf(String::isNotBlank)

/** The host an address of the form `scheme://authority` will contact, without user info and port, or empty. */
fun String.hostOrEmpty(): String {
    val afterScheme = substringAfter("://", missingDelimiterValue = "")
    if (afterScheme.isEmpty()) return ""
    val authority = afterScheme
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
        .substringAfterLast('@')
    return if (authority.startsWith("[")) {
        authority.substringBefore(']').removePrefix("[")
    } else {
        authority.substringBefore(':')
    }
}

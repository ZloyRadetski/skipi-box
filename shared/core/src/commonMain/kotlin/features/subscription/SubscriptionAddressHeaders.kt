// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

/** The provider's spare address of the subscription, fetched when its own address fails. */
internal const val SkipiFallbackUrlHeader = "skipi-fallback-url"

/** The domain the provider moved the subscription to: its address keeps everything but the host. */
internal const val SkipiDomainHeader = "skipi-domain"

/**
 * The fallback URL a response names: an HTTPS address, or "" when the provider sent the line empty to drop the
 * stored one. Null when the response names none or a URL that is not HTTPS.
 */
internal fun parseSubscriptionFallbackUrl(headers: Map<String, String>, bodyComments: Map<String, String>): String? {
    val value = (headers[SkipiFallbackUrlHeader] ?: bodyComments[SkipiFallbackUrlHeader] ?: return null).trim()
    if (value.isEmpty()) return ""
    return value.takeIf(String::isValidSubscriptionInstallUrl)
}

/** The new host, with a port when one is named, in lower case; null when the value is not a bare host. */
internal fun parseSubscriptionDomain(headers: Map<String, String>, bodyComments: Map<String, String>): String? {
    val raw = (headers[SkipiDomainHeader] ?: bodyComments[SkipiDomainHeader])?.trim() ?: return null
    // "https://example.com/" names the same host as "example.com".
    val authority = raw.substringAfter("://").removeSuffix("/").lowercase()
    return authority.takeIf(::isHostWithOptionalPort)
}

/**
 * [url] with its host replaced by [domain]. The scheme, path, query and fragment stay; the port stays unless
 * [domain] names one. Null when [url] is not an address with a host or already is on [domain].
 */
fun subscriptionUrlOnDomain(url: String, domain: String): String? {
    val trimmed = url.trim()
    val schemeEnd = trimmed.indexOf("://")
    if (schemeEnd <= 0 || trimmed.any(Char::isWhitespace)) return null
    val authorityStart = schemeEnd + 3
    val authorityEnd = trimmed.indexOfAny(charArrayOf('/', '?', '#'), authorityStart).let { if (it < 0) trimmed.length else it }
    val authority = trimmed.substring(authorityStart, authorityEnd)
    if (authority.isEmpty() || '@' in authority) return null
    val currentPort = authority.substringAfter(':', missingDelimiterValue = "")
    val newAuthority = if (':' in domain || currentPort.isEmpty()) domain else "$domain:$currentPort"
    if (newAuthority.equals(authority, ignoreCase = true)) return null
    return trimmed.substring(0, authorityStart) + newAuthority + trimmed.substring(authorityEnd)
}

private fun isHostWithOptionalPort(authority: String): Boolean {
    val host = authority.substringBefore(':')
    val port = authority.substringAfter(':', missingDelimiterValue = "")
    if (':' in authority && (port.isEmpty() || port.toIntOrNull() !in 1..65535)) return false
    if (host.isEmpty() || host.length > 253 || host.startsWith('.') || host.endsWith('.') || ".." in host) return false
    return host.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '.' }
}

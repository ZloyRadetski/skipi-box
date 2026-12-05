// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools.reachability

import engine.network.isDnsHostDomain
import engine.network.isIpAddress
import engine.network.isIpv4Address
import engine.network.isIpv6Address
import engine.network.toPortOrNull

/** What the checker opens: a web address over HTTP(S), or a bare TCP connect to host:port. */
sealed interface CheckAddress {
    /** The host as the user recognises it, without scheme, port or path. */
    val host: String

    /** One spelling per address: the form settings store and lists compare. */
    val key: String

    data class Web(val url: String) : CheckAddress {
        override val host: String get() = webHost(url).orEmpty()
        override val key: String get() = url
    }

    data class Socket(override val host: String, val port: Int) : CheckAddress {
        override val key: String get() = if (':' in host) "[$host]:$port" else "$host:$port"
    }

    companion object {
        /**
         * Reads what a user or a list writes: a domain (opened over HTTPS), a link, an IP address (connected to on
         * 443) or host:port. Null when it names nothing that can be checked.
         */
        fun parse(input: String): CheckAddress? {
            val text = input.trim()
            if (text.isEmpty() || text.any(Char::isWhitespace)) return null
            if ("://" in text) {
                val scheme = text.substringBefore("://").lowercase()
                if (scheme != "https" && scheme != "http") return null
                return Web(text).takeIf { webHost(text) != null }
            }
            if (text.startsWith("[")) {
                val host = text.substringAfter("[").substringBefore("]")
                val port = text.substringAfter("]", "").removePrefix(":").ifEmpty { "443" }.toPortOrNull()
                return if (isIpv6Address(host) && port != null) Socket(host, port) else null
            }
            if (isIpAddress(text)) return Socket(text, DefaultPort)
            if ('/' !in text && text.count { it == ':' } == 1) {
                val host = text.substringBefore(':').lowercase()
                val port = text.substringAfter(':').toPortOrNull() ?: return null
                return if (isIpv4Address(host) || isNamedHost(host)) Socket(host, port) else null
            }
            val host = text.substringBefore('/').lowercase()
            if (!isNamedHost(host)) return null
            val path = text.substring(host.length).ifEmpty { "/" }
            return Web("https://$host$path")
        }

        private const val DefaultPort = 443
    }
}

/** The host and port a connect to this address dials: a link's own port, or its scheme's. */
fun CheckAddress.endpoint(): Pair<String, Int> = when (this) {
    is CheckAddress.Socket -> host to port
    is CheckAddress.Web -> {
        val authority = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        val explicit = authority.substringAfterLast(']').substringAfter(':', "").toPortOrNull()
        host to (explicit ?: if (url.startsWith("http://", ignoreCase = true)) 80 else 443)
    }
}

private fun isNamedHost(host: String): Boolean = '.' in host.removeSuffix(".") && isDnsHostDomain(host)

/** The host of an http(s) link, or null when it has none that can be dialled. */
private fun webHost(url: String): String? {
    val authority = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        .substringAfter('@')
    val host = if (authority.startsWith("[")) {
        authority.substringAfter("[").substringBefore("]").takeIf(::isIpv6Address)
    } else {
        authority.substringBefore(':').lowercase()
    }
    return host?.takeIf { it.isNotEmpty() && (isIpAddress(it) || isDnsHostDomain(it)) }
}

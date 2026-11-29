// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import engine.network.toPortOrNull

/** A validated network endpoint exposed by a portable proxy-server model. */
data class ProxyServerEndpoint(
    val host: String,
    val port: Int,
)

/**
 * Returns the direct endpoint of a server when the model has one.
 * Strategy and chain entries intentionally have no single endpoint.
 */
fun ProxyServer<*>.connectionEndpointOrNull(): ProxyServerEndpoint? {
    return when (this) {
        is DirectEndpointProxyServer<*> -> endpoint(server, port)
        is Custom -> customXrayConfigProxyOutboundEndpoint(configJson)
            ?.let { endpoint -> ProxyServerEndpoint(endpoint.host, endpoint.port) }
        is LegacyVMess, is StrategyGroup, is ChainProxy -> null
    }
}

fun ProxyServer<*>.serverHost(): String = (this as? DirectEndpointProxyServer<*>)?.server.orEmpty()

/** The hosts to resolve before the tunnel is up: a raw JSON server has its own, any other the one it names. */
fun ProxyServer<*>.bootstrapHosts(): List<String> = when (this) {
    is Custom -> customXrayConfigProxyServerHosts(configJson)
    else -> listOf(serverHost()).filter(String::isNotBlank)
}

fun String.normalizedServerHost(): String {
    return trim().trim('[', ']')
}

private fun endpoint(host: String, port: String): ProxyServerEndpoint? {
    val parsedPort = port.toPortOrNull() ?: return null
    return host.trim()
        .takeIf(String::isNotEmpty)
        ?.let { ProxyServerEndpoint(it, parsedPort) }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import features.tools.reachability.CheckAddress
import features.tools.reachability.ProbeResult
import features.tools.reachability.ProbeStage
import features.tools.reachability.endpoint

/**
 * A probe that can only open a TCP connection, for a host whose own sockets cannot take the path asked for (Desktop
 * in TUN mode, where only Core dials around the tunnel). It sees whether an address connects, never TLS or HTTP.
 */
class ConnectOnlyProbe(
    /** Milliseconds to connect, or null when the connection failed. */
    private val connect: suspend (host: String, port: Int) -> Long?,
) : ReachabilityProbe {
    override suspend fun probe(address: CheckAddress, path: ProbePath): ProbeResult {
        val (host, port) = address.endpoint()
        return connect(host, port)?.let { ProbeResult.Connected(it) } ?: ProbeResult.Failed(ProbeStage.Connect)
    }
}

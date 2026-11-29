// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.network

import engine.proxy.LocalProxyRuntime
import java.io.IOException
import java.net.URL
import kotlin.test.assertFailsWith
import org.junit.Test

class TunnelNetworksTest {
    @Test
    fun tunnel_only_connection_never_falls_back_to_direct_network() {
        LocalProxyRuntime.clear()
        try {
            assertFailsWith<IOException> {
                TunnelNetworks.openTunnelHttpConnection(
                    context = null,
                    url = URL("https://speed.cloudflare.com/"),
                )
            }
        } finally {
            LocalProxyRuntime.clear()
        }
    }
}

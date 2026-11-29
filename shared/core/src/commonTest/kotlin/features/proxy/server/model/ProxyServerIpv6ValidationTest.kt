// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import engine.network.isIpv6Address
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProxyServerIpv6ValidationTest {
    private val invalid = listOf(
        ":1::",
        "1::2:",
        "::1:",
        ":1:2:3:4:5:6:7",
        "1.2.3.4::1",
        "::192.0.2.1:1",
        "1:2:3:4:5:6:7:192.0.2.1",
        "1:2:3:4:5::6:192.0.2.1",
        "::ffff:192.0.2.256",
    )
    private val valid = listOf(
        "::",
        "::1",
        "1::",
        "2001:db8::1",
        "1:2:3:4:5:6:7:8",
        "::ffff:192.0.2.1",
        "::192.0.2.1",
        "2001:db8::192.0.2.1",
        "1:2:3:4:5:6:192.0.2.1",
    )

    private fun isAcceptedAsServer(address: String) =
        Socks("name", "[$address]", "1080").validateBasic().isEmpty()

    @Test
    fun malformedIpv6ServerAddressesAreRejected() {
        invalid.forEach { address ->
            assertFalse(isAcceptedAsServer(address), "'$address' must be rejected as a server address")
        }
    }

    @Test
    fun wellFormedIpv6ServerAddressesAreAccepted() {
        valid.forEach { address ->
            assertTrue(isAcceptedAsServer(address), "'$address' must be accepted as a server address")
        }
    }

    @Test
    fun theSharedNetworkValidatorAgrees() {
        invalid.forEach { assertFalse(isIpv6Address(it), "'$it' must be rejected") }
        valid.forEach { assertTrue(isIpv6Address(it), "'$it' must be accepted") }
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import org.junit.Assert.assertEquals
import org.junit.Test

/** The host the confirmation dialog shows must be the host the subscription is downloaded from. */
class ExternalSubscriptionConfirmationTargetTest {
    @Test
    fun anAtSignInTheFragmentDoesNotReplaceTheHost() {
        assertTarget("evil.example.com", "https://evil.example.com#@trusted.example.net")
        assertTarget("evil.example.com", "https://evil.example.com/#@trusted.example.net")
    }

    @Test
    fun anAtSignInThePathOrQueryDoesNotReplaceTheHost() {
        assertTarget("evil.example.com", "https://evil.example.com/sub/@trusted.example.net")
        assertTarget("evil.example.com", "https://evil.example.com?u=@trusted.example.net")
    }

    @Test
    fun userInfoAndPortAreNotShownAsTheHost() {
        assertTarget("evil.example.com", "https://user@evil.example.com/sub")
        assertTarget("evil.example.com", "https://trusted.example.net:443@evil.example.com:8443/sub")
    }

    @Test
    fun anIpv6HostIsShownWhole() {
        assertTarget("2001:db8::1", "https://[2001:db8::1]:8443/sub")
    }

    private fun assertTarget(expected: String, url: String) {
        assertEquals(url, expected, externalSubscriptionConfirmationTarget(url))
    }
}

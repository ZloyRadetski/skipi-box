// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import kotlin.test.Test
import kotlin.test.assertEquals

class SubscriptionHwidTest {
    @Test
    fun theIdOfAnInstallationDoesNotChange() {
        // HMAC-SHA256 of "machine:Example OS:amd64:uuid-123" under the shipped salt.
        assertEquals(
            "b03d67a3ff211d295dc8b828bc90e4f944e67f5aefd94b168d6c0abbf1658218",
            subscriptionHwid(listOf("machine", "Example OS", "amd64", "uuid-123")),
        )
    }
}

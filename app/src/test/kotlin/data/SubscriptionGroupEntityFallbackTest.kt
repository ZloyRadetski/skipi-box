// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import app.SubscriptionGroupState
import kotlin.test.assertEquals
import org.junit.Test

class SubscriptionGroupEntityFallbackTest {
    @Test
    fun theFallbackUrlIsKeptInItsRow() {
        val group = SubscriptionGroupState(
            id = 3, name = "P", url = "https://sub.example.com/s", userAgent = "", updateInterval = "", enabled = true,
            fallbackUrl = "https://backup.example.net/s",
        )

        val entity = SubscriptionGroupEntity.from(position = 0, group = group)

        assertEquals("https://backup.example.net/s", entity.fallbackUrl)
        assertEquals("https://backup.example.net/s", entity.toState().fallbackUrl)
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

import features.logs.CoreLogTailerPollingPolicy
import org.junit.Test
import org.junit.Assert.assertEquals

class ConnectionAccessLogPollTest {
    @Test
    fun theAccessLogIsReadEverySecondOnlyWhileSomeoneLooksAtIt() {
        assertEquals(5_000L, connectionAccessLogPollMillis())
        CoreLogTailerPollingPolicy.acquireViewer().use {
            assertEquals(1_000L, connectionAccessLogPollMillis())
        }
        assertEquals(5_000L, connectionAccessLogPollMillis())
    }
}

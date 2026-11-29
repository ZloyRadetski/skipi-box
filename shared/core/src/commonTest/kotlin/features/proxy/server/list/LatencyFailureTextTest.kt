// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

import app.ProxyServerLatencyTesting
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LatencyFailureTextTest {
    @Test
    fun negativeNumbersAndFailureWordsAreFailures() {
        listOf("-1", " -1 ms", "Failed", "connect timeout", "TLS ERROR 5").forEach { text ->
            assertTrue(isLatencyFailureText(text), text)
        }
    }

    @Test
    fun measurementsBlankTextAndTheTestingMarkerAreNotFailures() {
        listOf("120 ms", "0", "", "  ", ProxyServerLatencyTesting).forEach { text ->
            assertFalse(isLatencyFailureText(text), text)
        }
    }
}

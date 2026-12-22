// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.proxy

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocalProxyRuntimeSessionTest {
    private val options = LocalProxyOptions(listenAddress = "127.0.0.1", port = 10808, username = "", password = "")

    @After
    fun tearDown() = LocalProxyRuntime.clear()

    @Test
    fun aRestartWithTheSameOptionsIsANewSession() {
        LocalProxyRuntime.update(options)
        val before = LocalProxyRuntime.session.value

        LocalProxyRuntime.clear()
        LocalProxyRuntime.update(options)

        assertNotEquals(before, LocalProxyRuntime.session.value)
    }

    @Test
    fun clearingAStoppedRuntimeAgainIsNotAChange() {
        LocalProxyRuntime.clear()
        val before = LocalProxyRuntime.session.value

        LocalProxyRuntime.clear()

        assertEquals(before, LocalProxyRuntime.session.value)
    }

    /** The gap of a restart has no tunnel: a request sent in it would leave directly and show the real address. */
    @Test
    fun waitingForTheTunnelLastsUntilItsProxyListens() = runTest {
        LocalProxyRuntime.clear()
        val waiting = async { LocalProxyRuntime.awaitRunning() }
        runCurrent()
        assertFalse(waiting.isCompleted)

        LocalProxyRuntime.update(options)
        runCurrent()

        assertTrue(waiting.isCompleted)
    }
}

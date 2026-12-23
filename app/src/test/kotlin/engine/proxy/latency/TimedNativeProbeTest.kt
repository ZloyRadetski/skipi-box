// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.proxy.latency

import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A ping's time limit measures the probe, not the queue in front of it. */
class TimedNativeProbeTest {
    private val slots = Semaphore(1)
    private val executor = Executors.newSingleThreadExecutor()

    @After
    fun stop() {
        executor.shutdownNow()
    }

    @Test
    fun waitingForASlotIsNotCountedAgainstTheTimeLimit() = runBlocking {
        slots.acquire()
        val result = async { runTimedNativeProbe(executor, slots, timeoutMillis = 200L) { 42L } }
        delay(500)
        slots.release()

        assertEquals(42L, result.await())
    }

    @Test
    fun aProbeCancelledInTheQueueTakesNoSlot() = runBlocking {
        slots.acquire()
        val probe = launch(start = CoroutineStart.UNDISPATCHED) {
            runTimedNativeProbe(executor, slots, timeoutMillis = 5_000L) { 1L }
        }
        probe.cancelAndJoin()
        slots.release()

        assertEquals(1, slots.availablePermits)
    }

    @Test
    fun aQueueThatNeverMovesStillEnds() = runBlocking {
        slots.acquire()

        assertNull(runTimedNativeProbe(executor, slots, timeoutMillis = 5_000L, slotWaitLimitMillis = 100L) { 1L })
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.proxy.latency

import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A probe slot is held exactly as long as the native call it stands for can still be running. */
class BoundedNativeProbeTest {
    private val slots = Semaphore(1)

    @Test
    fun aFinishedProbeReturnsItsResultAndItsSlot() = runBlocking {
        val executor = Executors.newSingleThreadExecutor()
        try {
            assertEquals(42L, runBoundedNativeProbe(executor, slots) { 42L })
            awaitFreeSlot()
        } finally {
            executor.shutdownNow()
        }
        Unit
    }

    @Test
    fun anySubmitFailureReturnsTheSlot() = runBlocking {
        // Starting a pool thread can fail with an Error, not only a RejectedExecutionException.
        val executor = object : ManualExecutor() {
            override fun execute(command: Runnable) {
                throw OutOfMemoryError("unable to create native thread")
            }
        }

        val outcome = async(Dispatchers.Default) {
            runCatching { runBoundedNativeProbe(executor, slots) { 1L } }
        }.await()

        assertTrue(outcome.exceptionOrNull() is OutOfMemoryError)
        assertEquals(1, slots.availablePermits)
    }

    @Test
    fun aProbeCancelledBeforeItStartsNeverRunsAndReturnsTheSlot() = runBlocking {
        val executor = ManualExecutor()
        val runs = AtomicInteger()
        val probe = launch(start = CoroutineStart.UNDISPATCHED) {
            runBoundedNativeProbe(executor, slots) { runs.incrementAndGet() }
        }

        probe.cancelAndJoin()
        executor.queued.forEach(Runnable::run)

        assertEquals(0, runs.get())
        assertEquals(1, slots.availablePermits)
    }

    @Test
    fun aProbeCancelledWhileRunningKeepsTheSlotUntilTheNativeCallReturns() = runBlocking {
        val executor = Executors.newSingleThreadExecutor()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        try {
            val probe = launch(Dispatchers.Default) {
                runBoundedNativeProbe(executor, slots) {
                    entered.countDown()
                    awaitUninterruptibly(release)
                }
            }
            assertTrue(entered.await(5, TimeUnit.SECONDS))

            probe.cancelAndJoin()
            assertEquals(0, slots.availablePermits)

            release.countDown()
            awaitFreeSlot()
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
        Unit
    }

    private fun awaitFreeSlot() {
        val deadline = System.currentTimeMillis() + 5_000
        while (slots.availablePermits == 0 && System.currentTimeMillis() < deadline) Thread.sleep(5)
        assertEquals(1, slots.availablePermits)
    }

    /** A native call does not return just because its thread is interrupted. */
    private fun awaitUninterruptibly(latch: CountDownLatch) {
        while (true) {
            try {
                latch.await()
                return
            } catch (_: InterruptedException) {
                continue
            }
        }
    }

    private open class ManualExecutor : AbstractExecutorService() {
        val queued = mutableListOf<Runnable>()
        override fun execute(command: Runnable) {
            queued += command
        }
        override fun shutdown() = Unit
        override fun shutdownNow(): MutableList<Runnable> = mutableListOf()
        override fun isShutdown(): Boolean = false
        override fun isTerminated(): Boolean = false
        override fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean = true
    }
}

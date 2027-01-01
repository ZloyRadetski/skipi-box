// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.proxy.server.model.ChainProxy
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.StrategyGroup
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Strategy groups are pinged as on Android: through their members, the best answer is the group's. */
class DesktopStrategyGroupLatencyTest {
    private fun server(name: String): ProxyServer<*> = ProxyServer.parse(
        "vless://8b4a2b20-c533-4d13-a3e0-bb0a8d9eb9c6@$name.example:443?security=tls#$name",
    )

    private val fast = server("fast")
    private val slow = server("slow")
    private val dead = server("dead")
    private val group = StrategyGroup(remarks = "Balancer")

    private fun tester(members: List<ProxyServer<*>>) = DesktopStrategyGroupAwareTester(
        members = { members },
        concurrency = 4,
        single = { candidate ->
            when (candidate) {
                fast -> DesktopServerLatencyResult.Success(40)
                slow -> DesktopServerLatencyResult.Success(210)
                else -> DesktopServerLatencyResult.Timeout
            }
        },
    )

    @Test
    fun aGroupGetsTheBestLatencyOfItsMembers() = runBlocking {
        assertEquals(DesktopServerLatencyResult.Success(40), tester(listOf(slow, dead, fast)).test(1, group))
    }

    @Test
    fun aGroupWithoutAnyAnsweringMemberIsAFailure() = runBlocking {
        assertTrue(tester(listOf(dead)).test(1, group) is DesktopServerLatencyResult.Error)
        assertTrue(tester(emptyList()).test(1, group) is DesktopServerLatencyResult.Error)
    }

    @Test
    fun anOrdinaryServerIsMeasuredAsBefore() = runBlocking {
        assertEquals(DesktopServerLatencyResult.Success(210), tester(emptyList()).test(2, slow))
    }

    @Test
    fun aGroupCanBePingedButAChainStillCannot() {
        assertTrue(fast.canBePingedOnDesktop())
        assertTrue(group.canBePingedOnDesktop())
        assertFalse(ChainProxy(remarks = "Chain").canBePingedOnDesktop())
    }

    @Test
    fun aGroupWithoutMembersSaysSoInsteadOfLookingLikeATimeout() {
        val result = DesktopServerLatencyResult.Error("No member of the group answered")

        assertEquals("No servers in group", desktopLatencyErrorText(group, result, noMembersText = "No servers in group"))
        assertEquals(null, desktopLatencyErrorText(group.copy(filter = "fast"), result, noMembersText = "No servers in group"))
        assertEquals(null, desktopLatencyErrorText(fast, result, noMembersText = "No servers in group"))
    }

    @Test
    fun aServerSharedByGroupsIsProbedOncePerRun() = runBlocking {
        // Every probe boots a Core instance and makes a network round trip; groups that share members, and a member
        // also pinged on its own, reuse the one answer of this run.
        val probes = java.util.concurrent.atomic.AtomicInteger()
        val members = (1..6).map { server("member$it") }
        val tester = DesktopStrategyGroupAwareTester(
            members = { members },
            concurrency = 2,
            single = {
                probes.incrementAndGet()
                kotlinx.coroutines.delay(10)
                DesktopServerLatencyResult.Success(40)
            },
        )

        val groups = (1..5).map { id -> async(kotlinx.coroutines.Dispatchers.Default) { tester.test(id, group) } }
        val lone = async(kotlinx.coroutines.Dispatchers.Default) { tester.test(10, members.first()) }
        groups.awaitAll()

        assertEquals(DesktopServerLatencyResult.Success(40), lone.await())
        assertEquals(6, probes.get())
    }

    @Test
    fun severalGroupsPingedAtOnceNeverRunMoreProbesThanTheConcurrencyLimit() = runBlocking {
        val running = java.util.concurrent.atomic.AtomicInteger()
        val peak = java.util.concurrent.atomic.AtomicInteger()
        val members = (1..6).map { server("member$it") }
        val tester = DesktopStrategyGroupAwareTester(
            members = { members },
            concurrency = 2,
            single = {
                val now = running.incrementAndGet()
                peak.updateAndGet { maxOf(it, now) }
                kotlinx.coroutines.delay(20)
                running.decrementAndGet()
                DesktopServerLatencyResult.Success(40)
            },
        )

        (1..5).map { id -> async(kotlinx.coroutines.Dispatchers.Default) { tester.test(id, group) } }
            .awaitAll()

        assertTrue(peak.get() <= 2, "peak probes ${peak.get()}")
    }

    /** A group gives up on a member it outran; the member's own row was waiting for the same probe. */
    @Test
    fun aServerWhoseSharedProbeWasGivenUpIsMeasuredAgain() = runBlocking {
        val probes = java.util.concurrent.atomic.AtomicInteger()
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val shared = DesktopStrategyGroupAwareTester(
            members = { emptyList() },
            concurrency = 4,
            single = {
                if (probes.incrementAndGet() == 1) {
                    started.complete(Unit)
                    kotlinx.coroutines.awaitCancellation()
                }
                DesktopServerLatencyResult.Success(210)
            },
        )
        val givenUp = async { shared.test(1, slow) }
        started.await()
        val row = async { shared.test(2, slow) }
        kotlinx.coroutines.yield()
        givenUp.cancel()

        assertEquals(DesktopServerLatencyResult.Success(210), kotlinx.coroutines.withTimeout(5_000) { row.await() })
    }

    @Test
    fun aCancelledPingDoesNotWaitForAProbeThatCannotBeInterrupted() = runBlocking {
        val release = java.util.concurrent.CountDownLatch(1)
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val ping = launch(kotlinx.coroutines.Dispatchers.Default) {
            awaitBlockingProbe {
                started.complete(Unit)
                release.await()
            }
        }
        started.await()
        try {
            kotlinx.coroutines.withTimeout(2_000) { ping.cancelAndJoin() }
        } finally {
            release.countDown()
        }
    }
}

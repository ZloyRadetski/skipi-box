// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** REQ-27: every write of settings.json goes through one store, so concurrent changes are not lost. */
class DesktopSettingsStoreTest {
    @Test
    fun concurrentUpdatesAreAllKeptAndSavedInOrder() = runBlocking<Unit> {
        val saved = CopyOnWriteArrayList<DesktopAppSettings>()
        val store = DesktopSettingsStore(
            initial = DesktopAppSettings(subscriptionUserAgents = emptyList()),
            save = { settings -> Thread.sleep(1); saved += settings; Result.success(Unit) },
        )

        (1..100).map { number ->
            async(Dispatchers.Default) {
                store.update { it.copy(subscriptionUserAgents = it.subscriptionUserAgents + "agent/$number") }
            }
        }.awaitAll()

        val expected = (1..100).map { "agent/$it" }.toSet()
        assertEquals(expected, store.state.value.subscriptionUserAgents.toSet())
        assertEquals(store.state.value, saved.last())
        assertEquals((1..100).toList(), saved.map { it.subscriptionUserAgents.size })
    }

    @Test
    fun theFileIsWrittenOffTheCallingThread() = runBlocking<Unit> {
        var savedOn = ""
        val store = DesktopSettingsStore(
            initial = DesktopAppSettings(),
            save = { savedOn = Thread.currentThread().name; Result.success(Unit) },
        )
        val uiThread = Executors.newSingleThreadExecutor { task -> Thread(task, "fake-ui-thread") }
        try {
            val result = withContext(uiThread.asCoroutineDispatcher()) {
                store.update { it.copy(languageTag = "ru") }
            }

            assertTrue(result.isSuccess)
            assertFalse(savedOn.startsWith("fake-ui-thread"), "saved on $savedOn")
        } finally {
            uiThread.shutdown()
        }
    }

    @Test
    fun aFailedSaveIsReportedToTheCaller() = runBlocking<Unit> {
        val store = DesktopSettingsStore(
            initial = DesktopAppSettings(),
            save = { Result.failure(java.io.IOException("disk full")) },
        )

        val result = store.update { it.copy(languageTag = "ru") }

        assertEquals("disk full", result.exceptionOrNull()?.message)
    }
}

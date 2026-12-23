// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import app.ProxyServerState
import features.proxy.server.model.HTTP
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AndroidAppStateStoreRecoveryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val databaseFile: File = context.getDatabasePath(SkipiDatabaseName).apply { parentFile!!.mkdirs() }

    private fun unreadableCopies(): List<File> = databaseFile.parentFile!!.listFiles().orEmpty()
        .filter { it.name.startsWith("$SkipiDatabaseName.unreadable-") }

    private fun awaitReady(store: AndroidAppStateStore) = runBlocking { withTimeout(20_000) { store.awaitReady() } }

    private fun server(id: Int) = ProxyServerState(id = id, server = HTTP(server = "node$id.example.com"), groupId = 1)

    private fun AndroidAppStateStore.addServer(id: Int) =
        update { it.copy(proxyServers = it.proxyServers + server(id), nextProxyServerId = id + 1) }

    private fun <T> onDisk(block: (SQLiteDatabase) -> T): T =
        SQLiteDatabase.openDatabase(databaseFile.path, null, SQLiteDatabase.OPEN_READWRITE).use(block)

    private fun serverIds(): List<Int> = onDisk { db ->
        db.rawQuery("SELECT id FROM proxy_servers ORDER BY position", null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getInt(0)) }
        }
    }

    private fun await(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 15_000_000_000L
        while (!runCatching(condition).getOrDefault(false)) {
            check(System.nanoTime() < deadline) { "Timed out waiting for $what" }
            Thread.sleep(20)
        }
    }

    private fun writeNewerSchema() {
        SQLiteDatabase.openOrCreateDatabase(databaseFile, null).use { db ->
            db.execSQL("CREATE TABLE from_the_future (value TEXT)")
            db.execSQL("INSERT INTO from_the_future VALUES ('keep me')")
            db.version = 99
        }
    }

    @Test
    fun aCorruptFileIsMovedAsideAndTheAppStartsFresh() {
        val garbage = "this is not a database ".repeat(500).toByteArray()
        databaseFile.writeBytes(garbage)

        val store = AndroidAppStateStore(context)
        awaitReady(store)
        store.addServer(1)

        await("the fresh database") { serverIds() == listOf(1) }
        assertArrayEquals(garbage, unreadableCopies().single().readBytes())
    }

    @Test
    fun aNewerSchemaIsMovedAsideNotDropped() {
        writeNewerSchema()

        awaitReady(AndroidAppStateStore(context))

        val copy = unreadableCopies().single { !it.name.endsWith("-journal") }
        SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals(99, db.version)
            db.rawQuery("SELECT value FROM from_the_future", null).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("keep me", cursor.getString(0))
            }
        }
    }

    @Test
    fun whenTheDatabaseCannotBeMovedItIsNeitherDeletedNorOverwritten() {
        writeNewerSchema()
        val original = databaseFile.readBytes()

        val store = AndroidAppStateStore(context, renameDatabaseFile = { _, _ -> false })
        awaitReady(store)
        val haptics = !store.currentState.enableHaptics
        store.update { it.copy(enableHaptics = haptics) }
        store.addServer(1)

        // Settings live in preferences and are still saved.
        await("the settings") { AppSettingsPreferences(context).load().enableHaptics == haptics }
        Thread.sleep(500)
        assertArrayEquals(original, databaseFile.readBytes())
        assertTrue(unreadableCopies().isEmpty())
    }

    @Test
    fun aFailedSaveKeepsTheDatabaseAndTheNextChangeSavesAgain() {
        val store = AndroidAppStateStore(context)
        awaitReady(store)
        store.addServer(1)
        await("the first save") { serverIds() == listOf(1) }
        val haptics = store.currentState.enableHaptics
        onDisk { it.execSQL("CREATE TRIGGER refuse BEFORE INSERT ON proxy_servers BEGIN SELECT RAISE(ABORT, 'full'); END") }

        store.update {
            it.copy(enableHaptics = !haptics, proxyServers = it.proxyServers + server(2), nextProxyServerId = 3)
        }
        await("the settings of the failed save") { AppSettingsPreferences(context).load().enableHaptics != haptics }
        Thread.sleep(1_000)

        assertEquals(listOf(1), serverIds())
        val triggers = onDisk { db ->
            db.rawQuery("SELECT COUNT(*) FROM sqlite_master WHERE name = 'refuse'", null).use { it.moveToFirst(); it.getInt(0) }
        }
        assertEquals("the database was replaced", 1, triggers)
        assertFalse(unreadableCopies().isNotEmpty())

        onDisk { it.execSQL("DROP TRIGGER refuse") }
        store.update { it.copy(enableHaptics = haptics) }

        await("the next save") { serverIds() == listOf(1, 2) }
        // The reverted setting must reach preferences although the failed save had already written the other value.
        await("the reverted setting") { AppSettingsPreferences(context).load().enableHaptics == haptics }
    }

    @Test
    fun resettingToStockRemovesTheMovedAsideCopies() = runBlocking {
        File(databaseFile.path + ".unreadable-1").writeText("old")
        File(databaseFile.path + ".unreadable-1-journal").writeText("old")
        val store = AndroidAppStateStore(context)
        awaitReady(store)

        store.resetToStockState()

        assertTrue(unreadableCopies().isEmpty())
    }

    /** Counts element reads, so a test can tell whether the list was walked again. */
    private class CountingList<T>(private val items: List<T>) : AbstractList<T>() {
        @Volatile
        var reads = 0
        override val size: Int get() = items.size
        override fun get(index: Int): T {
            reads++
            return items[index]
        }
    }

    @Test
    fun anUnrelatedChangeDoesNotWalkTheServerListForTheShownPings() {
        val store = AndroidAppStateStore(context)
        awaitReady(store)
        val servers = CountingList(listOf(server(1).copy(latency = "12")))
        store.update(persist = false) { it.copy(proxyServers = servers) }
        await("the list to be read") { servers.reads > 0 }
        Thread.sleep(300)
        val reads = servers.reads

        repeat(3) {
            store.update(persist = false) { it.copy(enableHaptics = !it.enableHaptics) }
            Thread.sleep(100)
        }

        assertEquals(reads, servers.reads)
    }
}

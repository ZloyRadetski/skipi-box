// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.AppState
import app.ProxyServerState
import app.SubscriptionGroupState
import features.proxy.server.model.HTTP
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AppStateDaoProxyServerTest {
    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        SkipiAppDatabase::class.java,
    ).build()
    private val dao = database.appStateDao()

    @After
    fun close() = database.close()

    private fun sql(statement: String) = database.openHelper.writableDatabase.execSQL(statement)

    private fun insertRow(id: Int, position: Int, group: Int, json: String) =
        sql("INSERT INTO proxy_servers (id, position, groupId, serverJson) VALUES ($id, $position, $group, '$json')")

    private fun rows(): List<ProxyServerEntity> = database.openHelper.writableDatabase
        .query("SELECT id, position, groupId, serverJson FROM proxy_servers ORDER BY position, id")
        .use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(ProxyServerEntity(cursor.getInt(0), cursor.getInt(1), cursor.getInt(2), cursor.getString(3)))
                }
            }
        }

    private fun row(id: Int) = rows().singleOrNull { it.id == id }

    private fun server(id: Int, group: Int = 1, host: String = "node$id.example.com") =
        ProxyServerState(id = id, server = HTTP(server = host), groupId = group)

    private fun group(id: Int) = SubscriptionGroupState(
        id = id,
        name = "g$id",
        url = "",
        userAgent = "",
        updateInterval = "",
        enabled = true,
        builtIn = false,
    )

    private fun state(vararg servers: ProxyServerState, groups: List<Int> = listOf(1, 2)) =
        AppState(proxyServers = servers.toList(), subscriptionGroups = groups.map(::group))

    private fun save(previous: AppState, next: AppState, replaceAll: Boolean = false) =
        runBlocking { dao.saveState(previous, next, replaceAll) }

    private fun load(): AppState = runBlocking { dao.loadState().toAppState(AppState(nextProxyServerId = 1)) }

    private val undecodable = """{"protocol":"from_the_future","payload":{}}"""
    private val removed = """{"protocol":"olcrtc","payload":{}}"""

    /** Servers 1 and 3 readable, 2 and 4 written by a version this one cannot read, in groups 1 and 2. */
    private fun seedWithUndecodable(): AppState {
        save(AppState(), state(server(1), server(3, group = 2)), replaceAll = true)
        sql("UPDATE proxy_servers SET position = 2 WHERE id = 3")
        insertRow(2, 1, 1, undecodable)
        insertRow(4, 3, 2, undecodable)
        return load()
    }

    @Test
    fun undecodableRowsSurviveListSaves() {
        val loaded = seedWithUndecodable()
        val kept = listOf(row(2), row(4))

        save(loaded, loaded.copy(proxyServers = loaded.proxyServers + server(5)))
        assertEquals(kept, listOf(row(2), row(4)))

        save(loaded, loaded.copy(proxyServers = emptyList()))
        assertEquals(kept, rows())

        save(AppState(), loaded, replaceAll = true)
        assertEquals(kept, listOf(row(2), row(4)))
        assertEquals(listOf(1, 3), load().proxyServers.map { it.id })
    }

    @Test
    fun theNextServerIdIsAboveAKeptRow() {
        assertEquals(5, seedWithUndecodable().nextProxyServerId)
    }

    @Test
    fun deletingAGroupDeletesItsUndecodableRows() {
        val loaded = seedWithUndecodable()

        save(loaded, loaded.copy(subscriptionGroups = listOf(group(1)), proxyServers = listOf(server(1))))

        assertEquals(listOf(1, 2), rows().map { it.id })
    }

    @Test
    fun deletingAnEmptyLookingGroupDeletesItsUndecodableRows() {
        save(AppState(), state(server(1)), replaceAll = true)
        insertRow(2, 1, 2, undecodable)
        val loaded = load()

        save(loaded, loaded.copy(subscriptionGroups = listOf(group(1))))

        assertEquals(listOf(1), rows().map { it.id })
    }

    @Test
    fun aServerReusingTheIdOfAKeptRowDoesNotOverwriteIt() {
        val loaded = seedWithUndecodable()

        save(loaded, loaded.copy(proxyServers = loaded.proxyServers + server(2, host = "restored.example.com")))

        assertTrue(row(2)!!.serverJson.contains("restored.example.com"))
        assertEquals(2, rows().count { it.serverJson == undecodable })
        assertEquals(5, rows().size)
    }

    @Test
    fun removedProtocolsAreStillDroppedOnTheNextServerSave() {
        save(AppState(), state(server(1)), replaceAll = true)
        insertRow(2, 1, 1, removed)
        val loaded = load()

        save(loaded, loaded.copy(proxyServers = loaded.proxyServers + server(3)))

        assertEquals(listOf(1, 3), rows().map { it.id })
    }

    private fun startWriteLog() {
        sql("CREATE TABLE write_log (entry TEXT)")
        sql("CREATE TRIGGER log_insert AFTER INSERT ON proxy_servers BEGIN INSERT INTO write_log VALUES ('insert ' || NEW.id); END")
        sql("CREATE TRIGGER log_delete AFTER DELETE ON proxy_servers BEGIN INSERT INTO write_log VALUES ('delete ' || OLD.id); END")
        sql("CREATE TRIGGER log_update AFTER UPDATE ON proxy_servers BEGIN INSERT INTO write_log VALUES ('update ' || NEW.id); END")
    }

    private fun writeLog(): List<String> = database.openHelper.writableDatabase
        .query("SELECT entry FROM write_log ORDER BY entry")
        .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
        .also { sql("DELETE FROM write_log") }

    @Test
    fun onlyChangedRowsAreWritten() {
        val first = state(server(1), server(2), server(3))
        save(AppState(), first, replaceAll = true)
        startWriteLog()

        val edited = state(server(1), server(2, host = "edited.example.com"), server(3))
        save(first, edited)
        // Replacing a row logs as its delete and its insert.
        assertEquals(listOf("delete 2", "insert 2"), writeLog())

        val added = state(*edited.proxyServers.toTypedArray(), server(4))
        save(edited, added)
        assertEquals(listOf("insert 4"), writeLog())

        val removedOne = state(server(1), edited.proxyServers[1], server(4))
        save(added, removedOne)
        assertEquals(listOf("delete 3", "update 4"), writeLog())

        val swapped = state(edited.proxyServers[1], server(1), server(4))
        save(removedOne, swapped)
        assertEquals(listOf("update 1", "update 2"), writeLog())
    }

    @Test
    fun theTableMatchesAFullReplacementEvenWhenStoredPositionsHaveGaps() {
        save(AppState(), state(server(1), server(2), server(3)), replaceAll = true)
        sql("UPDATE proxy_servers SET position = position * 2")
        val loaded = load()
        val next = state(server(3, group = 2), server(1), server(4), server(2, host = "moved.example.com"))

        save(loaded, next)

        assertEquals(next.proxyServers.mapIndexed(ProxyServerEntity::from), rows())
    }
}

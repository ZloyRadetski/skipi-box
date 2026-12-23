// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DatabaseRecoveryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val calls = mutableListOf<String>()

    private fun load(failures: Int, moveAsideWorks: Boolean = true) = runBlocking {
        var attempts = 0
        loadWithRecovery(
            load = {
                calls += "load"
                check(++attempts > failures) { "unreadable" }
                "content"
            },
            reopen = { calls += "reopen" },
            close = { calls += "close" },
            moveAside = { calls += "moveAside"; moveAsideWorks },
            onError = { _, _ -> },
        )
    }

    @Test
    fun aSingleFailureIsRetriedWithoutMovingAnything() {
        assertEquals(DatabaseLoad.Loaded("content"), load(failures = 1))
        assertEquals(listOf("load", "reopen", "load"), calls)
    }

    @Test
    fun aSecondFailureMovesTheDatabaseAsideAndStartsFresh() {
        assertEquals(DatabaseLoad.StartedFresh, load(failures = 2))
        assertEquals(listOf("load", "reopen", "load", "close", "moveAside", "reopen"), calls)
    }

    @Test
    fun aDatabaseThatCannotBeMovedBlocksTheSession() {
        assertEquals(DatabaseLoad.Blocked, load(failures = 2, moveAsideWorks = false))
        assertEquals(listOf("load", "reopen", "load", "close", "moveAside"), calls)
    }

    @Test
    fun aFailedSaveIsRetriedOnce() = runBlocking {
        var attempts = 0
        assertTrue(saveWithRetry({ check(++attempts > 1) }, { _, _ -> }))
        assertEquals(2, attempts)
        attempts = 0
        assertFalse(saveWithRetry({ attempts++; error("disk full") }, { _, _ -> }))
        assertEquals(2, attempts)
    }

    private fun databaseWithJournals(): File {
        val database = folder.newFile("skipi.db").apply { writeText("main") }
        File(database.path + "-journal").writeText("journal")
        File(database.path + "-wal").writeText("wal")
        return database
    }

    private fun names() = folder.root.list().orEmpty().sorted()

    @Test
    fun movingAsideKeepsEveryFileUnderAPairedName() {
        val database = databaseWithJournals()

        assertTrue(DatabaseQuarantine(database, clock = { 100L }).moveAside())

        assertEquals(
            listOf("skipi.db.unreadable-100", "skipi.db.unreadable-100-journal", "skipi.db.unreadable-100-wal"),
            names(),
        )
        assertEquals("main", File(folder.root, "skipi.db.unreadable-100").readText())
    }

    @Test
    fun aFailedMoveLeavesTheDatabaseAsItWas() {
        val database = databaseWithJournals()
        val quarantine = DatabaseQuarantine(
            database,
            rename = { from, to -> !from.name.endsWith("-wal") && from.renameTo(to) },
        )

        assertFalse(quarantine.moveAside())

        assertEquals(listOf("skipi.db", "skipi.db-journal", "skipi.db-wal"), names())
    }

    @Test
    fun onlyTheNewestCopiesAreKeptAndResetRemovesThemAll() {
        val database = File(folder.root, "skipi.db")
        var time = 0L
        val quarantine = DatabaseQuarantine(database, clock = { time })
        repeat(5) { index ->
            time = 100L + index
            database.writeText("copy $index")
            File(database.path + "-journal").writeText("journal")
            assertTrue(quarantine.moveAside())
        }

        assertEquals(
            listOf(102, 103, 104).flatMap { listOf("skipi.db.unreadable-$it", "skipi.db.unreadable-$it-journal") },
            names(),
        )

        quarantine.deleteCopies()
        assertEquals(emptyList<String>(), names())
    }
}

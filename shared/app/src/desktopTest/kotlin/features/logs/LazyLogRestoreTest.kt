// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.logs

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class LazyLogRestoreTest {
    private val directory: File = Files.createTempDirectory("lazy-logs").toFile()

    @AfterTest
    fun cleanUp() {
        directory.setWritable(true)
        directory.deleteRecursively()
    }

    private fun appRepository() = PersistedAppLogRepository("app") { message, error -> throw AssertionError(message, error) }

    private fun coreRepository() = XrayFileLogRepository("core") { message, error -> throw AssertionError(message, error) }

    private fun seedAppLog(file: File, vararg messages: String, time: String = currentLogTime()) {
        val previous = appRepository()
        previous.initialize(file)
        messages.forEach { previous.append("info", it, time) }
        previous.flushPendingWrites()
    }

    private fun CoreLogRepository.messages() = entries.value.map { it.message }

    @Test
    fun aLazyAppLogHoldsOnlyLiveLinesUntilAViewerAsks() = runBlocking {
        val file = File(directory, "app.log")
        seedAppLog(file, "old")
        val repository = appRepository()
        repository.append("info", "before initialize")

        repository.initialize(file, loadPreviousEntries = false)
        repository.append("info", "after initialize")

        assertEquals(listOf("before initialize", "after initialize"), repository.messages())
        repository.refresh()
        assertEquals(listOf("old", "before initialize", "after initialize"), repository.messages())
    }

    @Test
    fun theFirstLoadOfALazyAppLogSurvivesConstantAppends() = runBlocking {
        val file = File(directory, "app.log")
        seedAppLog(file, "old")
        val repository = appRepository()
        repository.initialize(file, loadPreviousEntries = false)
        val writer = thread { repeat(3000) { repository.append("info", "live $it") } }

        repository.refresh()
        val duringAppends = repository.messages()
        writer.join()
        repository.flushPendingWrites()

        assertEquals("old", duringAppends.first())
        assertEquals(listOf("old") + List(3000) { "live $it" }, repository.messages())
    }

    @Test
    fun aLazyAppLogDoesNotShowExpiredLines() = runBlocking {
        val file = File(directory, "app.log")
        seedAppLog(file, "expired", time = "2000-01-01 00:00:00")
        seedAppLog(file, "recent")
        val repository = appRepository()

        repository.initialize(file, retentionDays = 7, loadPreviousEntries = false)
        assertEquals(emptyList(), repository.messages())
        repository.refresh()

        assertEquals(listOf("recent"), repository.messages())
    }

    @Test
    fun aLazyCoreLogReadsItsFileOnlyWhenAViewerAsks() = runBlocking {
        val file = File(directory, "error.log")
        file.writeText("2000/01/01 10:00:00 [Info] expired\n${currentLogTime()} [Info] recent\n")
        val repository = coreRepository()

        repository.initialize(CoreLogFile(file.absolutePath, "error"), retentionDays = 7, loadPreviousEntries = false)
        assertEquals(emptyList(), repository.messages())
        repository.refresh()

        assertEquals(1, repository.entries.value.size)
        assertTrue(repository.messages().single().contains("recent"))
    }

    @Test
    fun theFirstLoadOfALazyCoreLogSurvivesAnAppendDuringTheRead() = runBlocking {
        val file = File(directory, "error.log")
        file.writeText("2026/01/01 10:00:00 [Info] old\n")
        val repository = coreRepository()
        repository.initialize(CoreLogFile(file.absolutePath, "error"), loadPreviousEntries = false)
        repository.afterRefreshRead = {
            repository.afterRefreshRead = {}
            file.appendText("2026/01/01 10:00:05 [Info] tailed\n")
            repository.append("info", "tailed", "2026-01-01 10:00:05")
        }

        repository.refresh()

        assertEquals(2, repository.entries.value.size, "entries: ${repository.entries.value}")
        assertTrue(repository.messages()[0].contains("old"))
        assertTrue(repository.messages()[1].contains("tailed"))
    }

    @Test
    fun appendsKeepAnUnreadFileBounded() {
        val file = File(directory, "bounded.log")
        file.writeText((1..10).joinToString("") { "line $it\n" })
        val store = BoundedLogFileStore(file = { file }, logTag = "t", maxLines = 5, trimExtraLines = 1) { _, _ -> }

        store.appendLine("new")

        assertEquals(listOf("line 7", "line 8", "line 9", "line 10", "new"), file.readLines())
    }

    @Test
    fun pruningWithNothingExpiredWritesNoStagedCopy() {
        val file = File(directory, "error.log")
        file.writeText("one\ntwo\n")
        val failures = mutableListOf<String>()
        val store = BoundedLogFileStore(file = { file }, logTag = "t", ownsFile = false) { message, _ -> failures += message }
        // A directory that takes no new files: any staged copy would fail and be reported.
        assertTrue(directory.setWritable(false))

        store.prune { true }

        assertEquals(emptyList(), failures)
    }

    @Test
    fun linesWrittenThroughAnOpenStreamAfterAPruneStayInTheLog() {
        val file = File(directory, "error.log")
        file.writeText("drop\nkeep\n")
        val store = BoundedLogFileStore(file = { file }, logTag = "t", ownsFile = false) { message, error ->
            throw AssertionError(message, error)
        }

        // Xray keeps its log open in append mode while it has lines to write.
        FileOutputStream(file, true).use { core ->
            store.prune { it != "drop" }
            core.write("later\n".toByteArray())
        }

        assertEquals(listOf("keep", "later"), file.readLines())
    }
}

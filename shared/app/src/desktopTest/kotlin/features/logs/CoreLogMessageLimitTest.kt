// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.logs

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class CoreLogMessageLimitTest {
    @Test
    fun anOversizedLineIsShortenedInTheInMemoryEntry() {
        val repository = InMemoryCoreLogRepository()

        repository.append("info", "x".repeat(CoreLogMaxMessageChars * 10))

        val message = repository.entries.value.single().message
        assertTrue(message.length <= CoreLogMaxMessageChars + 1, "length ${message.length}")
        assertTrue(message.startsWith("xxxx"))
        assertTrue(message.endsWith("…"))
    }

    @Test
    fun aLineWithinTheLimitIsKeptAsIs() {
        val repository = InMemoryCoreLogRepository()
        val line = "y".repeat(CoreLogMaxMessageChars)

        repository.append("info", line)

        assertEquals(line, repository.entries.value.single().message)
    }

    @Test
    fun theCommittedBatchHookStillSeesTheFullLine() {
        val seen = mutableListOf<String>()
        val repository = object : InMemoryCoreLogRepository() {
            override fun onAppended(lines: List<ParsedCoreLogLine>) {
                lines.forEach { seen += it.message }
            }
        }
        val line = "z".repeat(CoreLogMaxMessageChars * 2)

        repository.append("info", line)

        assertEquals(listOf(line), seen)
    }

    @Test
    fun anOversizedLineRestoredFromTheXrayLogIsShortenedOnStartAndOnRefresh() = runBlocking {
        val file = Files.createTempFile("skipi-xray-", ".log").toFile()
        try {
            file.writeText("2026/01/01 10:00:00 [Info] " + "x".repeat(CoreLogMaxMessageChars * 10) + "\n")
            val repository = XrayFileLogRepository("repo") { _, _ -> }

            repository.initialize(CoreLogFile(file.absolutePath, "error"))
            assertShortened(repository.entries.value.single().message)

            file.appendText("2026/01/01 10:00:01 [Info] " + "y".repeat(CoreLogMaxMessageChars * 10) + "\n")
            repository.refresh()
            assertEquals(2, repository.entries.value.size)
            repository.entries.value.forEach { assertShortened(it.message) }
        } finally {
            file.delete()
        }
    }

    @Test
    fun anOversizedEntryRestoredFromTheAppLogIsShortened() = runBlocking {
        val file = Files.createTempFile("skipi-app-", ".log").toFile()
        try {
            val first = PersistedAppLogRepository("app") { _, _ -> }
            first.initialize(file)
            first.append("info", "z".repeat(CoreLogMaxMessageChars * 10), "2026-01-01 10:00:00")
            first.flushPendingWrites()

            val restored = PersistedAppLogRepository("app") { _, _ -> }
            restored.initialize(file)

            assertShortened(restored.entries.value.single().message)
        } finally {
            file.delete()
        }
    }

    @Test
    fun replacingEntriesWithShortenedOnesDoesNotShortenThemAgain() {
        class Replaceable : InMemoryCoreLogRepository() {
            fun replace(entries: List<CoreLogEntry>) = replaceEntries(entries)
        }
        val repository = Replaceable()
        repository.append("info", "x".repeat(CoreLogMaxMessageChars * 2))
        val once = repository.entries.value.single().message

        repository.replace(repository.entries.value.toList())

        assertEquals(once, repository.entries.value.single().message)
    }

    private fun assertShortened(message: String) {
        assertTrue(message.length <= CoreLogMaxMessageChars + 1, "length ${message.length}")
        assertTrue(message.endsWith("…"))
    }
}

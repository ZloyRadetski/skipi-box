// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.logs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Core (Xray) log viewer backed by a bounded log file: restores the previous session sorted by
 * time, applies the retention period and re-reads the file on refresh. Hosts supply the file
 * location through [initialize].
 */
open class XrayFileLogRepository(
    private val logTag: String,
    private val onFailure: (message: String, error: Throwable) -> Unit,
) : InMemoryCoreLogRepository() {
    private val restoredPreviousLogs = AtomicBoolean(false)
    private var logFile: CoreLogFile? = null
    /** Set while the file is still unread; expired lines are dropped when it is first read. */
    @Volatile
    private var unreadRetentionDays: Int? = null
    private val fileStore = BoundedLogFileStore(
        file = { logFile?.let { File(it.path) } },
        logTag = logTag,
        // Xray owns this file and a tailer follows it: prune must not rewrite it for a line window.
        ownsFile = false,
        onFailure = onFailure,
    )

    /**
     * With [loadPreviousEntries] false the file is not touched here: the entries hold only what arrives in this
     * process until a viewer calls [refresh].
     */
    fun initialize(logFile: CoreLogFile, retentionDays: Int = 0, loadPreviousEntries: Boolean = true) {
        this.logFile = logFile
        if (loadPreviousEntries) {
            restorePreviousLogs(retentionDays)
        } else if (restoredPreviousLogs.compareAndSet(false, true)) {
            unreadRetentionDays = retentionDays
        }
    }

    override fun pruneOlderThanDays(days: Int) {
        super.pruneOlderThanDays(days)
        val file = logFile ?: return
        if (days <= 0) return
        pruneFile(file, days)
    }

    private fun pruneFile(file: CoreLogFile, days: Int) {
        fileStore.prune { line ->
            val parsed = parseCoreLogLine(line, file.defaultLevel) ?: return@prune true
            !parsed.isOlderThanDays(days)
        }
    }

    override suspend fun refresh() {
        val file = logFile ?: return
        // Lines the tailer publishes while the file is read are not in that read; replacing then
        // would drop them. The in-memory list is already current in that case, so keep it.
        val changesBefore = changeCount()
        val restoredLines = withContext(Dispatchers.IO) {
            unreadRetentionDays?.takeIf { it > 0 }?.let { days -> pruneFile(file, days) }
            readRestoredLines(file)
        }
        afterRefreshRead()
        val replaced = replaceRestoredLines(restoredLines, onlyIfUnchangedSince = changesBefore)
        // Before the first read the entries lack the previous session, so it cannot be skipped: read again
        // while appends wait.
        if (!replaced && unreadRetentionDays != null) {
            withContext(Dispatchers.IO) {
                withFrozenEntries { replaceRestoredLines(readRestoredLines(file)) }
            }
        }
        unreadRetentionDays = null
    }

    /** Test seam: runs between reading the file and replacing the entries. */
    internal var afterRefreshRead: () -> Unit = {}

    private fun restorePreviousLogs(retentionDays: Int = 0) {
        val file = logFile ?: return
        if (!restoredPreviousLogs.compareAndSet(false, true) || entries.value.isNotEmpty()) {
            if (retentionDays > 0) pruneOlderThanDays(retentionDays)
            return
        }

        if (retentionDays > 0) pruneFile(file, retentionDays)
        replaceRestoredLines(readRestoredLines(file))
    }

    private fun readRestoredLines(file: CoreLogFile): List<RestoredCoreLogLine> {
        var order = 0L
        // Lines without a timestamp continue the line before them and sort with its time, so they
        // keep file order instead of floating to the front under an empty key.
        var inheritedTime = ""
        return fileStore
            .readLastLines()
            .mapNotNull { line ->
                parseCoreLogLine(line, file.defaultLevel)?.let { parsedLine ->
                    parsedLine.time?.let { inheritedTime = it }
                    RestoredCoreLogLine(
                        order = order++,
                        sortTime = inheritedTime,
                        parsedLine = parsedLine,
                    )
                }
            }
            .sortedWith(
                compareBy<RestoredCoreLogLine> { it.sortTime }
                    .thenBy { it.order },
            )
            .takeLast(MaxEntries)
    }

    private fun replaceRestoredLines(
        restoredLines: List<RestoredCoreLogLine>,
        onlyIfUnchangedSince: Long? = null,
    ): Boolean {
        val restored =
            restoredLines.mapIndexed { index, restoredLine ->
                val parsedLine = restoredLine.parsedLine
                CoreLogEntry(
                    id = index + 1L,
                    time = parsedLine.time ?: currentLogTime(),
                    level = parsedLine.level,
                    message = parsedLine.message,
                )
            }
        if (onlyIfUnchangedSince != null) return replaceEntriesIfUnchanged(onlyIfUnchangedSince, restored)
        replaceEntries(restored)
        return true
    }
}

private data class RestoredCoreLogLine(
    val order: Long,
    val sortTime: String,
    val parsedLine: ParsedCoreLogLine,
)

private const val MaxEntries = CoreLogMaxEntries

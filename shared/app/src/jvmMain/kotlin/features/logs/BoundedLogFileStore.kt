// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.logs

import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.channels.Channels

class BoundedLogFileStore(
    private val file: () -> File?,
    private val logTag: String,
    private val maxLines: Int = CoreLogMaxEntries,
    /**
     * True when this store is the only writer of the file and keeps it to the last [maxLines] lines.
     * False for a file another process owns (Xray's log, followed by a tailer): [prune] then looks
     * at every line and rewrites the file only when the predicate drops one, because a rewrite
     * shrinks the file under the tailer and must not happen for the sake of a line window.
     */
    private val ownsFile: Boolean = true,
    private val trimExtraLines: Int = LogFileTrimExtraLines,
    private val onFailure: (message: String, error: Throwable) -> Unit,
) {
    private val lock = Any()
    /** Lines in the file, or [UnknownLineCount] until it is first read or appended to. */
    private var lineCount = UnknownLineCount

    fun appendLine(line: String) = appendLines(listOf(line))

    /** Appends [lines] with one file open, trimming once afterwards if the bound was exceeded. */
    fun appendLines(lines: List<String>) {
        if (lines.isEmpty()) return
        val logFile = file() ?: return
        synchronized(lock) {
            runCatching {
                logFile.parentFile?.mkdirs()
                if (lineCount == UnknownLineCount) lineCount = countLines(logFile)
                logFile.appendText(lines.joinToString(separator = "\n", postfix = "\n"))
                lineCount += lines.size
                if (lineCount > maxLines + trimExtraLines) {
                    trimLocked(logFile)
                }
            }.onFailure { error ->
                reportFailure("append to", logFile, error)
            }
        }
    }

    fun clear() {
        val logFile = file() ?: return
        synchronized(lock) {
            runCatching {
                logFile.parentFile?.mkdirs()
                logFile.writeText("")
                lineCount = 0
            }.onFailure { error ->
                reportFailure("clear", logFile, error)
            }
        }
    }

    fun prune(predicate: (String) -> Boolean) {
        val logFile = file() ?: return
        synchronized(lock) {
            runCatching {
                if (ownsFile) {
                    val lines = readLastLinesLocked(logFile)
                    val filtered = lines.filter(predicate)
                    if (filtered.size != lines.size) {
                        logFile.writeText(
                            filtered.joinToString(separator = "\n", postfix = if (filtered.isEmpty()) "" else "\n")
                        )
                        lineCount = filtered.size
                    }
                } else {
                    pruneStreamingLocked(logFile, predicate)
                }
            }.onFailure { error ->
                reportFailure("prune", logFile, error)
            }
        }
    }

    fun readLastLines(): List<String> {
        val logFile = file() ?: return emptyList()
        return synchronized(lock) {
            readLastLinesLocked(logFile).also { lines -> lineCount = lines.size }
        }
    }

    private fun trimLocked(logFile: File) {
        val lines = readLastLinesLocked(logFile)
        logFile.writeText(
            lines.joinToString(separator = "\n", postfix = if (lines.isEmpty()) "" else "\n"),
        )
        lineCount = lines.size
    }

    /**
     * A file somebody else writes (Xray's) has no size bound, so it is filtered line by line through a sibling file
     * and never held in memory; nothing is written when nothing is to be dropped. The result goes back into the
     * same file: Core keeps it open in append mode, and lines written to a replaced file would be lost.
     */
    private fun pruneStreamingLocked(logFile: File, predicate: (String) -> Boolean) {
        if (!logFile.exists() || !logFile.isFile) return
        if (logFile.useLines(Charsets.UTF_8) { lines -> lines.all(predicate) }) return
        val staged = File.createTempFile("${logFile.name}.", ".prune", logFile.parentFile)
        try {
            var kept = 0
            val filteredLength = logFile.length()
            staged.bufferedWriter(Charsets.UTF_8).use { out ->
                BoundedInputStream(logFile.inputStream(), filteredLength).reader(Charsets.UTF_8).useLines { lines ->
                    lines.filter(predicate).forEach { line ->
                        out.write(line)
                        out.write("\n")
                        kept++
                    }
                }
            }
            overwriteInPlace(logFile, staged, filteredLength)
            lineCount = kept
        } finally {
            staged.delete()
        }
    }

    /** Puts [staged] in place of the first [filteredLength] bytes of [logFile] and keeps what was appended since. */
    private fun overwriteInPlace(logFile: File, staged: File, filteredLength: Long) {
        RandomAccessFile(logFile, "rw").use { target ->
            val appended = ByteArray((target.length() - filteredLength).coerceAtLeast(0L).toInt())
            if (appended.isNotEmpty()) {
                target.seek(filteredLength)
                target.readFully(appended)
            }
            target.seek(0L)
            staged.inputStream().use { input -> input.copyTo(Channels.newOutputStream(target.channel)) }
            target.write(appended)
            target.setLength(target.filePointer)
        }
    }

    private fun countLines(logFile: File): Int =
        if (logFile.isFile) logFile.useLines(Charsets.UTF_8) { lines -> lines.count() } else 0

    private fun readLastLinesLocked(logFile: File): List<String> {
        if (!logFile.exists() || !logFile.isFile || maxLines <= 0) {
            return emptyList()
        }

        return runCatching {
            val lines = ArrayDeque<String>(maxLines)
            forEachTailLine(logFile) { line ->
                if (lines.size == maxLines) {
                    lines.removeFirst()
                }
                lines.addLast(line)
            }
            lines.toList()
        }.onFailure { error ->
            reportFailure("read", logFile, error)
        }.getOrDefault(emptyList())
    }

    /**
     * The whole lines within the last [TailWindowBytes] of the file: Xray's log has no size bound, so it is not
     * read from the start. A line that begins before the window is left out.
     */
    private fun forEachTailLine(logFile: File, action: (String) -> Unit) {
        RandomAccessFile(logFile, "r").use { file ->
            val windowStart = file.length() - TailWindowBytes
            // One byte earlier, to tell whether the window starts on a line boundary.
            if (windowStart > 0) file.seek(windowStart - 1)
            val input = Channels.newInputStream(file.channel).buffered()
            if (windowStart > 0) input.skipPastLineBreak()
            input.reader(Charsets.UTF_8).forEachLine(action)
        }
    }

    private fun InputStream.skipPastLineBreak() {
        while (true) {
            val byte = read()
            if (byte < 0 || byte == '\n'.code) return
        }
    }

    private fun reportFailure(action: String, logFile: File, error: Throwable) {
        onFailure("Failed to $action $logTag file: ${logFile.absolutePath}", error)
    }
}

/** The first [remaining] bytes of a stream, so lines appended while it is read are left for the caller. */
private class BoundedInputStream(input: InputStream, private var remaining: Long) : FilterInputStream(input) {
    override fun read(): Int {
        if (remaining <= 0L) return -1
        return super.read().also { byte -> if (byte >= 0) remaining-- }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (remaining <= 0L) return -1
        val count = super.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
        if (count > 0) remaining -= count
        return count
    }
}

private const val UnknownLineCount = -1
private const val TailWindowBytes = 8L * 1024L * 1024L

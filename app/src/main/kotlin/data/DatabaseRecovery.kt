// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import utils.runCatchingCancellable
import java.io.File

/** What the start-up load found. */
internal sealed interface DatabaseLoad<out T> {
    data class Loaded<T>(val value: T) : DatabaseLoad<T>

    /** The old files were moved aside; the database is a new, empty one. */
    data object StartedFresh : DatabaseLoad<Nothing>

    /** The database can be neither read nor moved; nothing may be written over it. */
    data object Blocked : DatabaseLoad<Nothing>
}

/**
 * Loads without ever deleting user data: a failed load is retried once on a reopened database, then the
 * files are moved aside and the app continues with an empty one.
 */
internal suspend fun <T> loadWithRecovery(
    load: suspend () -> T,
    reopen: () -> Unit,
    close: () -> Unit,
    moveAside: () -> Boolean,
    onError: (String, Throwable) -> Unit,
): DatabaseLoad<T> {
    suspend fun attempt(message: String, prepare: () -> Unit): DatabaseLoad.Loaded<T>? =
        runCatchingCancellable {
            prepare()
            DatabaseLoad.Loaded(load())
        }.onFailure { error -> onError(message, error) }.getOrNull()

    attempt("Failed to load app state, trying again") {}?.let { return it }
    attempt("Failed to load app state again, moving the database aside", reopen)?.let { return it }
    val movedAside = runCatchingCancellable {
        close()
        moveAside().also { moved -> if (moved) reopen() }
    }.onFailure { error -> onError("Failed to move the database aside", error) }.getOrDefault(false)
    return if (movedAside) DatabaseLoad.StartedFresh else DatabaseLoad.Blocked
}

/**
 * Saves with one retry. A save is one transaction, so a failed one leaves the stored content as it was
 * and there is nothing to repair; returns false to let the caller save again with the next change.
 */
internal suspend fun saveWithRetry(save: suspend () -> Unit, onError: (String, Throwable) -> Unit): Boolean {
    repeat(2) {
        runCatchingCancellable { save() }
            .onSuccess { return true }
            .onFailure { error -> onError("Failed to persist app state", error) }
    }
    return false
}

/** Keeps the files of a database that could not be opened, under `<name>.unreadable-<millis>`. */
internal class DatabaseQuarantine(
    private val databaseFile: File,
    private val rename: (File, File) -> Boolean = File::renameTo,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val copyName = Regex(
        "${Regex.escape(databaseFile.name)}\\.unreadable-(\\d+)(${FileSuffixes.filter(String::isNotEmpty).joinToString("|")})?",
    )

    /**
     * Moves the database and its journals away together, or nothing at all. The journals keep their
     * suffix behind the new name, so SQLite can still open the copy with them.
     */
    fun moveAside(): Boolean {
        var stamp = clock()
        while (FileSuffixes.any { suffix -> copyFile(stamp, suffix).exists() }) stamp++
        val moved = mutableListOf<Pair<File, File>>()
        for (suffix in FileSuffixes) {
            val source = File(databaseFile.path + suffix)
            if (!source.exists()) continue
            val target = copyFile(stamp, suffix)
            if (!rename(source, target)) {
                moved.asReversed().forEach { (from, to) -> rename(to, from) }
                return false
            }
            moved += source to target
        }
        prune()
        return true
    }

    fun deleteCopies() {
        copies().values.flatten().forEach(File::delete)
    }

    private fun prune() {
        val copies = copies()
        copies.keys.sorted().dropLast(KeptCopies).forEach { stamp -> copies.getValue(stamp).forEach(File::delete) }
    }

    private fun copies(): Map<Long, List<File>> = databaseFile.parentFile?.listFiles().orEmpty()
        .mapNotNull { file -> copyName.matchEntire(file.name)?.let { it.groupValues[1].toLong() to file } }
        .groupBy({ it.first }, { it.second })

    private fun copyFile(stamp: Long, suffix: String) = File("${databaseFile.path}.unreadable-$stamp$suffix")

    private companion object {
        const val KeptCopies = 3

        /** The database itself first: without it the journals are not replayed into a new database. */
        val FileSuffixes = listOf("", "-journal", "-wal", "-shm")
    }
}

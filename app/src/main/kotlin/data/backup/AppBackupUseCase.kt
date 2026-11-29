// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data.backup

import android.content.Context
import android.net.Uri
import app.AppState
import app.ProjectInfo
import app.R
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import system.MaxBackupFileBytes
import system.readUserFileText
import features.backup.decodeAppBackup as decodeSharedAppBackup
import features.backup.encodeAppBackup as encodeSharedAppBackup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import features.backup.AppBackupFile

internal class AppBackupUseCase(
    private val context: Context,
    private val filePicker: suspend () -> Uri?,
    private val fileCreator: suspend (String) -> Uri?,
    /** Building and parsing the JSON of a large backup must not run on the caller's (main) thread. */
    private val serializationDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val appContext = context.applicationContext

    suspend fun export(state: AppState): Boolean {
        val uri = fileCreator(defaultBackupFileName()) ?: return false
        val content = withContext(serializationDispatcher) {
            val backup = state.toAppBackupFile(
                createdAtMillis = System.currentTimeMillis(),
                appVersionName = ProjectInfo.VERSION_NAME,
                appVersionCode = ProjectInfo.VERSION_CODE,
            )
            encodeAppBackup(backup)
        }
        withContext(Dispatchers.IO) {
            val output = appContext.contentResolver.openOutputStream(uri)
                ?: error(appContext.getString(R.string.error_backup_file_open_failed))
            output.writer(Charsets.UTF_8).use { writer ->
                writer.write(content)
            }
        }
        return true
    }

    suspend fun readRestorePreview(): AppBackupRestorePreview? {
        val uri = filePicker() ?: return null
        val content = withContext(Dispatchers.IO) {
            val input = appContext.contentResolver.openInputStream(uri)
                ?: error(appContext.getString(R.string.error_backup_file_open_failed))
            input.use { stream -> stream.readUserFileText(MaxBackupFileBytes) }
        }
        return withContext(serializationDispatcher) { decodeAppBackup(content).toRestorePreview() }
    }
}

internal fun encodeAppBackup(backup: AppBackupFile): String =
    encodeSharedAppBackup(backup)

internal fun decodeAppBackup(content: String): AppBackupFile =
    decodeSharedAppBackup(content)

private fun defaultBackupFileName(): String {
    val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    return "skipi-backup-$timestamp.json"
}

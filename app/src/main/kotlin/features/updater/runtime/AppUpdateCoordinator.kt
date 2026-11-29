// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.updater.runtime

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.AppState
import app.skipi.app.store.AppStateStore
import data.AndroidAppStateStore
import features.updater.AppUpdateChannel
import features.updater.AppUpdateDownloadStatus
import features.updater.AppUpdateRestoreAction
import features.updater.AppUpdateInfo
import features.updater.isSameReleaseAs
import features.updater.AppUpdateNotifier
import features.updater.SelfUpdateEnabled
import features.updater.UpdateCheckResult
import features.updater.GitHubReleaseChecker
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

internal sealed interface AppUpdateCheckOutcome {
    data class UpdateAvailable(val update: AppUpdateInfo) : AppUpdateCheckOutcome
    data object UpToDate : AppUpdateCheckOutcome
    data object NotModified : AppUpdateCheckOutcome
    data object Failed : AppUpdateCheckOutcome
}

/**
 * Serializes release checks and makes the discovered update durable before any
 * download job is enqueued. This is deliberately separate from the Compose UI.
 */
internal class AppUpdateCheckCoordinator(
    context: Context,
    private val stateStore: AppStateStore,
    private val enabled: Boolean = SelfUpdateEnabled,
) {
    private val appContext = context.applicationContext
    private val checkMutex = Mutex()

    /**
     * Moves the update check to [channel]. The offer found on the old channel is dropped and the new
     * channel starts without a cached ETag or TTL, so the next check asks GitHub right away.
     */
    suspend fun changeChannel(channel: AppUpdateChannel) = checkMutex.withLock {
        if (stateStore.currentState.appUpdateChannel == channel) return@withLock
        stateStore.update { state -> state.withAppUpdateChannel(channel) }
        AppUpdateCheckStore(appContext, channel).invalidate()
    }

    suspend fun checkLatestRelease(): AppUpdateCheckOutcome = checkMutex.withLock {
        if (!enabled) return@withLock AppUpdateCheckOutcome.UpToDate
        val channel = stateStore.currentState.appUpdateChannel
        val checkStore = AppUpdateCheckStore(appContext, channel)
        val checker = GitHubReleaseChecker(appContext, viaProxy = stateStore.currentState.updateAppViaProxy)
        val conditionalResult = checker.checkLatestReleaseResult(channel, checkStore.eTag())
        // Older app versions persisted the ETag but not the discovered update.
        // A 304 in that state must not hide the update forever after process death.
        val result = if (
            conditionalResult == UpdateCheckResult.NotModified &&
            stateStore.currentState.availableAppUpdate == null
        ) {
            checker.checkLatestReleaseResult(channel)
        } else {
            conditionalResult
        }
        when (result) {
            is UpdateCheckResult.Success -> {
                checkStore.recordSuccessfulCheck(result.eTag)
                val update = result.update
                var notify = false
                stateStore.update { state ->
                    val transition = state.appUpdateState().applyCheckedRelease(update)
                    notify = transition.notify
                    state.withAppUpdateState(transition.state)
                }
                if (update == null) {
                    AppUpdateCheckOutcome.UpToDate
                } else {
                    if (notify) AppUpdateNotifier.showUpdateAvailable(appContext, update)
                    AppUpdateCheckOutcome.UpdateAvailable(update)
                }
            }

            UpdateCheckResult.NotModified -> {
                checkStore.recordSuccessfulCheck(checkStore.eTag())
                AppUpdateCheckOutcome.NotModified
            }

            UpdateCheckResult.Failed -> AppUpdateCheckOutcome.Failed
        }
    }
}

/** A single durable owner for update download work. */
internal class AppUpdateDownloadCoordinator(
    context: Context,
    private val stateStore: AppStateStore,
    private val enabled: Boolean = SelfUpdateEnabled,
) {
    private val appContext = context.applicationContext
    private val workManager by lazy { WorkManager.getInstance(appContext) }

    fun enqueue(update: AppUpdateInfo, automatic: Boolean) {
        if (!enabled) return
        if (!stateStore.currentState.appUpdateState().needsDownloadWork(update, automatic)) return

        stateStore.update { state -> state.updatingAppUpdate { withQueuedDownload(update, automatic) } }
        enqueueWork(update, automatic, ExistingWorkPolicy.REPLACE)
    }

    /** Reattaches WorkManager to a persisted transfer after process recreation. */
    fun restorePendingDownload() {
        if (!enabled) return
        val state = stateStore.currentState
        val update = state.availableAppUpdate ?: return
        val updateState = state.appUpdateState()
        val apkFileExists = state.appUpdateApkFilePath?.let(::File)?.isFile == true
        when (val action = updateState.restoreAction(apkFileExists)) {
            AppUpdateRestoreAction.None -> Unit
            AppUpdateRestoreAction.ResetToAvailable ->
                stateStore.update { it.updatingAppUpdate { withAvailableUpdate(update) } }
            is AppUpdateRestoreAction.Resume -> enqueueWork(
                update = update,
                automatic = action.automatic,
                policy = ExistingWorkPolicy.KEEP,
            )
        }
    }

    fun markDownloading(update: AppUpdateInfo) {
        stateStore.update { state -> state.updatingAppUpdate { markDownloading(update) } }
    }

    fun markProgress(update: AppUpdateInfo, downloadedBytes: Long, totalBytes: Long) {
        // Shown only, not saved: it changes every few percent and a resumed transfer reports it again.
        stateStore.update(persist = false) { state ->
            state.updatingAppUpdate { markProgress(update, downloadedBytes, totalBytes) }
        }
    }

    fun markReady(update: AppUpdateInfo, apkFilePath: String) {
        stateStore.update { state -> state.updatingAppUpdate { markReady(update, apkFilePath) } }
    }

    fun markFailed(update: AppUpdateInfo, errorMessage: String) {
        stateStore.update { state -> state.updatingAppUpdate { markFailed(update, errorMessage) } }
    }

    private fun enqueueWork(
        update: AppUpdateInfo,
        automatic: Boolean,
        policy: ExistingWorkPolicy,
    ) {
        val request = OneTimeWorkRequestBuilder<AppUpdateDownloadWorker>()
            .setConstraints(appUpdateDownloadConstraints(automatic))
            .setInputData(
                workDataOf(
                    AppUpdateDownloadVersionCodeInputKey to update.versionCode,
                    AppUpdateDownloadVersionNameInputKey to update.versionName,
                    AppUpdateDownloadAutomaticInputKey to automatic,
                ),
            )
            .build()
        workManager.enqueueUniqueWork(AppUpdateDownloadWorkName, policy, request)
    }
}

/**
 * A download the user asked for has no network constraint: Android reports a network as connected only after its own
 * probe passes, and where that probe is blocked the work stayed queued at 0%. Without a network the transfer fails
 * and is retried. An automatic one still waits for unmetered Wi-Fi and a charger.
 */
internal fun appUpdateDownloadConstraints(automatic: Boolean): Constraints = Constraints.Builder()
    .apply {
        if (automatic) {
            setRequiredNetworkType(NetworkType.UNMETERED)
            setRequiresCharging(true)
        }
    }
    .build()

internal const val AppUpdateDownloadWorkName = "app-update-download"
internal const val AppUpdateDownloadVersionCodeInputKey = "app_update_download_version_code"
internal const val AppUpdateDownloadVersionNameInputKey = "app_update_download_version_name"
internal const val AppUpdateDownloadAutomaticInputKey = "app_update_download_automatic"

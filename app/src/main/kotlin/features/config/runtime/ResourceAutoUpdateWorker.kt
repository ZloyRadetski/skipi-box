// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config.runtime

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.SkipiApplication
import features.resources.resourceFileUpdateOptions
import features.resources.resourceFileUpdateSource
import features.resources.runtime.AndroidResourceFileRepository
import features.resources.runtime.XrayResourceFileScope
import features.resources.runtime.prebuildProfileGeoFiles
import utils.runCatchingCancellable
import features.resources.resourceFileScope

internal class ResourceAutoUpdateWorker(
    appContext: Context,
    workerParameters: WorkerParameters,
) : CoroutineWorker(appContext, workerParameters) {
    override suspend fun doWork(): Result {
        val configId = inputData.getInt(TrafficConfigIdKey, -1)
        if (configId == -1) return Result.success()
        val application = applicationContext as? SkipiApplication ?: return Result.failure()
        application.stateStore.awaitReady()
        val state = application.stateStore.state.value
        val config = state.trafficConfigs.firstOrNull { it.id == configId }
            ?: return Result.success()
        if (!config.resourceSettings.autoUpdate) {
            return Result.success()
        }
        return runCatchingCancellable {
            val resourceSettings = config.resourceSettings
            val scope = config.resourceFileScope()
            val options = state.resourceFileUpdateOptions(resourceSettings.userAgent)
            val source = resourceSettings.resourceFileUpdateSource()
            val repository = AndroidResourceFileRepository(application.applicationContext)
            repository.update(
                scope = scope,
                source = source,
                options = options,
                customResourceFiles = resourceSettings.customFiles,
            )
            // A new version is cut now, not on the next Connect.
            application.applicationContext.prebuildProfileGeoFiles(scope, config.rawConfig)
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}

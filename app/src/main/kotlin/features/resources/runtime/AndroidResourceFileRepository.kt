// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.runtime

import features.resources.runtime.ResourceFileDownloadResult
import features.resources.runtime.downloadUnlessUnchanged
import engine.network.SocksProxyEndpoint
import android.content.Context
import android.net.Uri
import app.R
import features.config.TrafficConfigCustomResourceFile
import features.resources.ResourceFileKind
import features.resources.ResourceFilesStatus
import features.resources.ResourceFileUpdateSource
import engine.proxy.LocalProxyLoopbackAddress
import engine.proxy.LocalProxyRuntime
import engine.network.isPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import features.resources.ResourceFileDownloadCancelledException
import features.resources.ResourceFileUpdateDownload
import features.resources.ResourceFileUpdateDownloadPlan
import features.resources.ResourceFileUpdateOptions
import features.resources.ResourceFileUpdateTarget
import features.resources.toUpdateTarget
import features.resources.planAllResourceFileDownloads
import features.resources.planBuiltInResourceFileDownload
import features.resources.planCustomResourceFileDownload

internal class AndroidResourceFileRepository(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val downloader = AndroidResourceFileDownloader(appContext)

    private fun store(scope: XrayResourceFileScope): AndroidResourceFileStore =
        AndroidResourceFileStore(appContext, scope)

    suspend fun status(
        scope: XrayResourceFileScope,
        customResourceFiles: List<TrafficConfigCustomResourceFile> = emptyList(),
    ): ResourceFilesStatus =
        withContext(Dispatchers.IO) {
            store(scope).status(customResourceFiles)
        }

    suspend fun synchronizeBundledFilesAfterPackageUpdate(scope: XrayResourceFileScope) {
        withContext(Dispatchers.IO) {
            store(scope).synchronizeBundledFilesAfterPackageUpdate(scope.resourceFileSource)
        }
    }

    suspend fun deleteCustom(
        scope: XrayResourceFileScope,
        customFile: TrafficConfigCustomResourceFile,
        customResourceFiles: List<TrafficConfigCustomResourceFile>,
    ): ResourceFilesStatus = withContext(Dispatchers.IO) {
        val store = store(scope)
        store.deleteCustom(customFile)
        store.currentStatus(customResourceFiles)
    }

    suspend fun renameCustom(
        scope: XrayResourceFileScope,
        previousFile: TrafficConfigCustomResourceFile,
        customFile: TrafficConfigCustomResourceFile,
        customResourceFiles: List<TrafficConfigCustomResourceFile>,
    ): ResourceFilesStatus = withContext(Dispatchers.IO) {
        val store = store(scope)
        store.renameCustom(previousFile, customFile)
        store.currentStatus(customResourceFiles)
    }

    suspend fun update(
        scope: XrayResourceFileScope,
        source: ResourceFileUpdateSource,
        options: ResourceFileUpdateOptions,
        customResourceFiles: List<TrafficConfigCustomResourceFile> = emptyList(),
        onTargetFinished: (ResourceFileUpdateTarget) -> Unit = {},
    ): ResourceFilesStatus = withContext(Dispatchers.IO) {
        updateTargets(
            plan = planAllResourceFileDownloads(
                scope = scope,
                source = source,
                customFiles = customResourceFiles,
            ),
            options = options,
            customResourceFiles = customResourceFiles,
            onTargetFinished = onTargetFinished,
        )
    }

    suspend fun update(
        scope: XrayResourceFileScope,
        kind: ResourceFileKind,
        source: ResourceFileUpdateSource,
        options: ResourceFileUpdateOptions,
        customResourceFiles: List<TrafficConfigCustomResourceFile> = emptyList(),
        onTargetFinished: (ResourceFileUpdateTarget) -> Unit = {},
    ): ResourceFilesStatus = withContext(Dispatchers.IO) {
        updateTargets(
            plan = planBuiltInResourceFileDownload(
                scope = scope,
                kind = kind,
                source = source,
            ),
            options = options,
            customResourceFiles = customResourceFiles,
            onTargetFinished = onTargetFinished,
        )
    }

    suspend fun updateCustom(
        scope: XrayResourceFileScope,
        customFile: TrafficConfigCustomResourceFile,
        options: ResourceFileUpdateOptions,
        customResourceFiles: List<TrafficConfigCustomResourceFile> = emptyList(),
        onTargetFinished: (ResourceFileUpdateTarget) -> Unit = {},
    ): ResourceFilesStatus = withContext(Dispatchers.IO) {
        updateTargets(
            plan = planCustomResourceFileDownload(
                scope = scope,
                file = customFile,
            ),
            options = options,
            customResourceFiles = customResourceFiles,
            onTargetFinished = onTargetFinished,
        )
    }

    private fun updateTargets(
        plan: ResourceFileUpdateDownloadPlan,
        options: ResourceFileUpdateOptions,
        customResourceFiles: List<TrafficConfigCustomResourceFile>,
        onTargetFinished: (ResourceFileUpdateTarget) -> Unit,
    ): ResourceFilesStatus {
        val scope = plan.scope
        val store = store(scope)
        val downloads = plan.downloads.map { download -> download.toDownloadTarget(store) }
        val progress = ResourceFileBatchProgress(downloads.map { it.displayName })
        return executeResourceFileUpdateBatch(
            plan = plan,
            currentStatus = { store.currentStatus(customResourceFiles) },
            prepareSession = {
                store.dataDir.mkdirs()
                ResourceFileDownloadCancellation.begin()
                val notifier = AndroidResourceFileDownloadNotifier(
                    context = appContext,
                    notificationsEnabled = options.showNotifications,
                )
                val downloadProxy = options.toDownloadProxy()
                if (downloadProxy != null) {
                    AndroidResourceFileLogger.info(
                        "Resource file update will use local proxy ${downloadProxy.host}:${downloadProxy.port}",
                    )
                }
                val userAgent = options.userAgent.ifBlank { null }
                ResourceFileUpdateBatchSession(
                    updateFile = { _, index, _ ->
                        val download = downloads[index]
                        val started = progress.snapshot()
                        notifier.showProgress(started.fileName, progress = started.percent, force = true)
                        val planned = plan.downloads[index]
                        val result = downloadUnlessUnchanged(
                            validators = store.geoValidators(planned),
                            keepUnchanged = { store.keepNotModified(planned) },
                        ) { validators ->
                            downloader.download(download.url, download.targetFile, downloadProxy, userAgent, validators) { downloadedBytes, totalBytes ->
                                val shown = progress.report(index, downloadedBytes, totalBytes)
                                notifier.showProgress(fileName = shown.fileName, progress = shown.percent)
                            }
                        }
                        if (result is ResourceFileDownloadResult.Downloaded) {
                            download.applyPermissions()
                            // A geo file moves into the shared library: the profile keeps only what its rules read.
                            store.adoptDownloaded(planned, result.validators)
                        }
                        progress.finish(index)
                    },
                    notifyComplete = { notifier.showComplete() },
                    reportFailure = { error ->
                        if (error is ResourceFileDownloadCancelledException) {
                            AndroidResourceFileLogger.info("Resource file update cancelled")
                            runCatching { notifier.showCancelled() }
                        } else {
                            AndroidResourceFileLogger.error("Failed to update resource files", error)
                            runCatching { notifier.showFailed(error.message ?: error::class.simpleName.orEmpty()) }
                        }
                    },
                )
            },
            markSource = { source -> store.markResourceFileSource(source) },
            mapCancellationError = {
                ResourceFileDownloadCancelledException(
                    appContext.getString(R.string.resource_file_download_notification_cancelled),
                )
            },
            runTasks = parallelResourceFileTaskRunner(),
            onFileUpdated = { download -> onTargetFinished(download.toUpdateTarget()) },
        )
    }

    private fun ResourceFileUpdateDownload.toDownloadTarget(
        store: AndroidResourceFileStore,
    ): ResourceFileDownloadTarget = when (this) {
        is ResourceFileUpdateDownload.BuiltIn -> ResourceFileDownloadTarget(
            displayName = kind.displayName,
            url = url,
            targetFile = store.file(kind),
            applyPermissions = { store.applyPermissions(kind) },
        )

        is ResourceFileUpdateDownload.Custom -> ResourceFileDownloadTarget(
            displayName = file.name,
            url = url,
            targetFile = store.file(file),
        )
    }

    suspend fun replaceCustom(
        scope: XrayResourceFileScope,
        customFile: TrafficConfigCustomResourceFile,
        uri: Uri,
        customResourceFiles: List<TrafficConfigCustomResourceFile> = emptyList(),
    ): ResourceFilesStatus = withContext(Dispatchers.IO) {
        val store = store(scope)
        store.replaceCustom(customFile, uri)
        store.currentStatus(customResourceFiles)
    }

    suspend fun replace(
        scope: XrayResourceFileScope,
        kind: ResourceFileKind,
        uri: Uri,
        customResourceFiles: List<TrafficConfigCustomResourceFile> = emptyList(),
    ): ResourceFilesStatus = withContext(Dispatchers.IO) {
        val store = store(scope)
        store.replace(kind, uri)
        store.currentStatus(customResourceFiles)
    }

    suspend fun restoreBundled(
        scope: XrayResourceFileScope,
        kind: ResourceFileKind,
        customResourceFiles: List<TrafficConfigCustomResourceFile> = emptyList(),
    ): ResourceFilesStatus = withContext(Dispatchers.IO) {
        val store = store(scope)
        store.restoreBundled(kind, scope.resourceFileSource)
        store.currentStatus(customResourceFiles)
    }
}

private data class ResourceFileDownloadTarget(
    val displayName: String,
    val url: String,
    val targetFile: java.io.File,
    val applyPermissions: () -> Unit = {},
)

private fun ResourceFileUpdateOptions.toDownloadProxy(): SocksProxyEndpoint? {
    if (!useRunningProxy) return null
    val runtimeOptions = LocalProxyRuntime.current()
    val port = runtimeOptions?.port
        ?: fallbackProxyPort?.takeIf(Int::isPort)
        ?: error("Local proxy port is unavailable")
    return SocksProxyEndpoint(
        host = LocalProxyLoopbackAddress,
        port = port,
        username = runtimeOptions?.username ?: fallbackProxyUsername,
        password = runtimeOptions?.password ?: fallbackProxyPassword,
    )
}

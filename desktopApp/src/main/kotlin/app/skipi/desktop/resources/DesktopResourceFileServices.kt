// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.ProjectInfo
import features.config.TrafficConfigState
import features.config.runtime.TrafficConfigRefreshTarget
import features.config.runtime.shouldRunGeoResourceAutoUpdate
import features.resources.ResourceFileScope
import features.resources.geo.GeoInstaller
import features.resources.ResourceFileUpdateOptions
import features.resources.ResourceFileUpdateCoordinator
import features.resources.ResourceFileUpdateRequest
import features.resources.resourceFileUpdateSource
import features.resources.runtime.ResourceFileDownloadCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.LocalProxyXrayConfigOptions
import java.nio.file.Files
import java.nio.file.Path
import features.resources.resourceFileScope

/** App-lifetime Desktop composition of resource storage, operations, manual queue, and updates. */
internal class DesktopResourceFileServices(
    scope: CoroutineScope,
    private val resourceFiles: DesktopProfileResourceFiles,
    private val readSettings: () -> DesktopAppSettings,
    private val readProfile: (Int) -> TrafficConfigState?,
    private val activeProxy: () -> LocalProxyXrayConfigOptions?,
    private val prepareFeedback: (ResourceFileUpdateOptions) -> DesktopResourceFileUpdateFeedback,
    pickFile: suspend () -> Path?,
    private val bundledUpdatedAtMillis: () -> Long = ::desktopResourceAssetsUpdatedAtMillis,
) {
    private val runner = DesktopResourceFileUpdateRunner(
        resourceFiles = resourceFiles,
        resolveProxy = { options -> resolveDesktopResourceFileDownloadProxy(options, activeProxy()) },
        prepareFeedback = prepareFeedback,
    )

    /**
     * The one installer of provider geo files the app does not bundle: the banner reads its state, and Connect and
     * the selected profile's watcher ask it for what a profile is missing. Downloads go through the running core when
     * there is one.
     */
    val geoInstaller: GeoInstaller = resourceFiles.createDownloader().let { downloader ->
        GeoInstaller(resourceFiles.geoLibrary(), scope) { url, target, onProgress ->
            val proxy = activeProxy()?.let { runtime ->
                DesktopSubscriptionSocksProxy(host = "127.0.0.1", port = runtime.socksPort, username = runtime.username, password = runtime.password)
            }
            downloader.download(url, target, proxy = proxy, onProgress = onProgress)
        }
    }

    /**
     * Binds [profile]'s files and waits for the provider files nothing serves yet. False when some could not be
     * installed: the connection goes on, and the rules that need them stay unapplied.
     */
    suspend fun installGeoFiles(profile: TrafficConfigState): Boolean = withContext(Dispatchers.IO) {
        val dataDir = runCatching { resourceFiles.prepare(profile, bundledUpdatedAtMillis()).dataDir }
            .onFailure { DesktopLogger.warn("ResourceFiles", "Could not prepare geo files of profile ${profile.id}", it) }
            .getOrNull() ?: return@withContext false
        runCatching { geoInstaller.installFor(dataDir) }
            .onFailure { DesktopLogger.warn("ResourceFiles", "Geo install failed for profile ${profile.id}", it) }
            .getOrDefault(false)
    }

    /**
     * Cuts [profile]'s files ahead of Connect for what its config names and the last connect read; see
     * [features.resources.geo.prebuildGeoFiles]. Never right before a connect, which cuts for exactly what it reads.
     */
    suspend fun prebuildGeoFiles(profile: TrafficConfigState) = withContext(Dispatchers.IO) {
        runCatching {
            features.resources.geo.prebuildGeoFiles(resourceFiles.snapshot(profile).dataDir, profile.rawConfig, resourceFiles.geoLibrary())
        }.onFailure { DesktopLogger.warn("ResourceFiles", "Could not cut the geo files of profile ${profile.id} ahead", it) }
            .getOrNull()
            ?.takeIf { it.rebuilt.isNotEmpty() }
            ?.let { DesktopLogger.info("ResourceFiles", "Cut ahead for profile ${profile.id}: ${it.rebuilt.joinToString()}") }
        Unit
    }

    suspend fun storageUsage(scope: ResourceFileScope) = withContext(Dispatchers.IO) { resourceFiles.storageUsage(scope) }

    val operations = DesktopResourceFileOperations(
        resourceFiles = resourceFiles,
        pickFile = pickFile,
    )

    val queue = ResourceFileUpdateCoordinator(
        scope = scope,
        execute = { request, onTargetFinished -> runner.execute(request, onTargetFinished) },
        cancelRunning = { ResourceFileDownloadCancellation.cancel() },
    )

    /** Captures the current Desktop settings and actual local proxy availability for this request. */
    fun optionsForUserAgent(userAgent: String): ResourceFileUpdateOptions =
        readSettings().resourceFileUpdateOptions(
            userAgent = userAgent,
            proxyRunning = activeProxy() != null,
        )

    /** Re-reads the requested profile and runs the current automatic plan outside the manual queue. */
    suspend fun updateAutomatically(profileId: Int) {
        val profile = readProfile(profileId) ?: return
        if (!shouldRunGeoResourceAutoUpdate(profileId, listOf(profile.toRefreshTarget()))) return

        runner.execute(
            ResourceFileUpdateRequest.All(
                scope = profile.resourceFileScope(),
                source = profile.resourceSettings.resourceFileUpdateSource(),
                options = optionsForUserAgent(profile.resourceSettings.userAgent),
                customResourceFiles = profile.resourceSettings.customFiles,
            ),
        )
        // A new version is cut now, not on the next Connect.
        prebuildGeoFiles(profile)
    }

    /**
     * Frees the space of full geo copies and of profiles that are gone ([profiles] are all the live ones); see
     * [features.resources.cleanUpGeoFiles].
     */
    suspend fun cleanUpGeoFiles(profiles: List<TrafficConfigState>) = withContext(Dispatchers.IO) {
        resourceFiles.cleanUpGeoFiles(
            liveProfiles = profiles.map { it.resourceFileScope() },
            bundledUpdatedAtMillis = bundledUpdatedAtMillis(),
        )
    }

    /** Applies package-update restoration to the active profile, or Android's (1, 0) fallback scope. */
    suspend fun synchronizeBundledFilesAfterPackageUpdate(profile: TrafficConfigState?) {
        val scope = profile?.let {
            it.resourceFileScope()
        } ?: ResourceFileScope(trafficConfigId = 1, resourceFileSource = 0)

        withContext(Dispatchers.IO) {
            resourceFiles.prepare(
                scope = scope,
                bundledUpdatedAtMillis = bundledUpdatedAtMillis(),
                restoreAfterPackageUpdate = true,
            )
        }
    }

    private fun TrafficConfigState.toRefreshTarget() = TrafficConfigRefreshTarget(
        id = id,
        sourceUrl = sourceUrl,
        autoUpdate = autoUpdate,
        updateLocked = updateLocked,
        updateInterval = updateInterval,
        resourceAutoUpdate = resourceSettings.autoUpdate,
        resourceUpdateInterval = resourceSettings.updateInterval,
    )
}

/** Use the packaged code location's timestamp as Desktop's bundle update fact. */
private fun desktopResourceAssetsUpdatedAtMillis(): Long = runCatching {
    val location = DesktopResourceFileServices::class.java.protectionDomain?.codeSource?.location
        ?: return@runCatching 0L
    Files.getLastModifiedTime(Path.of(location.toURI())).toMillis()
}.getOrDefault(0L)

internal fun desktopResourceProfileFallbackUserAgent(): String =
    versionedDesktopProfileResourceUserAgent(ProjectInfo.VERSION_NAME)

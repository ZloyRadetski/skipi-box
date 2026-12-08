// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.runtime

import android.content.Context
import engine.network.SocksProxyEndpoint
import engine.proxy.LocalProxyLoopbackAddress
import engine.proxy.LocalProxyRuntime
import features.resources.geo.GeoInstaller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

private val geoInstallScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

@Volatile
private var installer: GeoInstaller? = null

/**
 * The app's one installer of provider geo files: the banner reads its state, and Connect and the active profile's
 * watcher ask it for what a profile is missing. Downloads go through the running tunnel when there is one.
 */
internal fun Context.geoInstaller(): GeoInstaller = installer ?: synchronized(geoInstallScope) {
    installer ?: run {
        val appContext = applicationContext ?: this
        val downloader = AndroidResourceFileDownloader(appContext)
        GeoInstaller(appContext.geoLibrary(), geoInstallScope) { url, target, onProgress ->
            downloader.download(url, target, proxy = runningTunnelProxy(), onProgress = onProgress)
        }.also { installer = it }
    }
}

/** Installs what the files of the profile in [profileDir] need and nothing serves yet; false when some could not be. */
internal suspend fun Context.installMissingGeoFiles(profileDir: File): Boolean {
    val installed = runCatching { geoInstaller().installFor(profileDir) }
    installed.exceptionOrNull()?.let { AndroidResourceFileLogger.warn("Geo install failed for ${profileDir.name}", it) }
    return installed.getOrDefault(false)
}

private fun runningTunnelProxy(): SocksProxyEndpoint? {
    val runtime = LocalProxyRuntime.current() ?: return null
    return SocksProxyEndpoint(
        host = LocalProxyLoopbackAddress,
        port = runtime.port,
        username = runtime.username,
        password = runtime.password,
    )
}

/**
 * Binds the profile's files and waits, with the banner showing progress, for the provider files
 * nothing serves yet. A failure does not stop the connection: the rules that need the file go unapplied.
 */
internal suspend fun Context.installProfileGeoFiles(scope: XrayResourceFileScope?): Boolean =
    kotlinx.coroutines.withContext(Dispatchers.IO) {
        val dataDir = runCatching { prepareXrayResourceFilePaths(scope = scope).dataDir }
            .onFailure { AndroidResourceFileLogger.warn("Could not prepare geo files before connecting", it) }
            .getOrNull() ?: return@withContext false
        installMissingGeoFiles(File(dataDir))
    }

/**
 * Cuts the files of the profile in [scope] ahead of Connect for what [profileConfigJson] names and the last connect
 * read; see [features.resources.geo.prebuildGeoFiles]. Never before a connect, which cuts for exactly what it reads.
 */
internal suspend fun Context.prebuildProfileGeoFiles(scope: XrayResourceFileScope, profileConfigJson: String) =
    kotlinx.coroutines.withContext(Dispatchers.IO) {
        runCatching {
            val dataDir = xrayResourceFilesDir(scope)
            features.resources.geo.prebuildGeoFiles(dataDir, profileConfigJson, geoLibrary())
        }.onFailure { AndroidResourceFileLogger.warn("Could not cut the geo files of profile ${scope.trafficConfigId} ahead", it) }
            .getOrNull()
            ?.takeIf { it.rebuilt.isNotEmpty() }
            ?.let { AndroidResourceFileLogger.info("Cut ahead for profile ${scope.trafficConfigId}: ${it.rebuilt.joinToString()}") }
        Unit
    }

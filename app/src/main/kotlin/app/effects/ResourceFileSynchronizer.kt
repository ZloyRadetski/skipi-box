// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.effects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import app.skipi.app.store.AppStateStore
import data.AndroidAppStateStore
import app.activeTrafficConfig
import features.logs.AppLog
import features.resources.ResourceFileUseCase
import features.resources.runtime.XrayResourceFileScope
import features.resources.runtime.cleanUpGeoFiles
import features.resources.runtime.logAppStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import features.resources.runtime.installProfileGeoFiles
import features.resources.runtime.prebuildProfileGeoFiles
import kotlinx.coroutines.withContext
import utils.runCatchingCancellable
import features.resources.resourceFileScope

@Composable
internal fun ResourceFileSynchronizer(
    resourceFileUseCase: ResourceFileUseCase,
    stateStore: AppStateStore,
) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(resourceFileUseCase, stateStore) {
        runCatchingCancellable {
            val activeConfig = stateStore.state.value.activeTrafficConfig()
            resourceFileUseCase.synchronizeBundledFilesAfterPackageUpdate(
                scope = activeConfig?.resourceFileScope() ?: XrayResourceFileScope(trafficConfigId = 1, resourceFileSource = 0),
            )
        }
            .onFailure { error ->
                AppLog.warn(
                    LogTag,
                    "Failed to synchronize bundled resource files",
                    error,
                )
            }
        // Only once the profiles are loaded: an unloaded list would look like every profile is gone.
        runCatchingCancellable {
            (stateStore as? AndroidAppStateStore)?.awaitReady() ?: return@runCatchingCancellable
            AppLog.info(LogTag, "Cleaning up geo files")
            val profiles = stateStore.state.value.trafficConfigs.map { config ->
                config.resourceFileScope()
            }
            withContext(Dispatchers.IO) {
                context.logAppStorage("before geo clean-up")
                context.cleanUpGeoFiles(profiles)
                context.logAppStorage("after geo clean-up")
            }
        }.onFailure { error -> AppLog.warn(LogTag, "Failed to clean up geo files", error) }
    }
    // A profile whose provider names files the app does not bundle gets them now, not at Connect, and its files are
    // cut ahead so Connect finds them ready.
    LaunchedEffect(stateStore) {
        (stateStore as? AndroidAppStateStore)?.awaitReady()
        stateStore.state
            .map { state -> state.activeTrafficConfig()?.let { it.resourceFileScope() to it.rawConfig } }
            .distinctUntilChanged()
            .collectLatest { active ->
                val (scope, rawConfig) = active ?: return@collectLatest
                context.installProfileGeoFiles(scope)
                context.prebuildProfileGeoFiles(scope, rawConfig)
            }
    }
}

private const val LogTag = "ResourceFileSync"

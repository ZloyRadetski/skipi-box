// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The one writer of `settings.json`: every change is computed and saved under one lock, so two writers never
 * overwrite each other with stale snapshots. A host that keeps the live settings itself passes them back from the
 * transform (`update { liveSettings }`): whichever write runs last then saves the newest value.
 */
internal class DesktopSettingsStore(
    initial: DesktopAppSettings,
    private val save: (DesktopAppSettings) -> Result<Unit>,
) {
    private val lock = Any()
    private val saved = MutableStateFlow(initial)

    /** What was last saved. */
    val state: StateFlow<DesktopAppSettings> = saved.asStateFlow()

    /** Applies [transform] and saves the result off the calling thread. */
    suspend fun update(transform: (DesktopAppSettings) -> DesktopAppSettings): Result<DesktopAppSettings> =
        withContext(Dispatchers.IO) { commit(transform) }

    /** The blocking form for the synchronous repository contracts. */
    fun write(settings: DesktopAppSettings): Result<Unit> = commit { settings }.map { }

    private fun commit(transform: (DesktopAppSettings) -> DesktopAppSettings): Result<DesktopAppSettings> =
        synchronized(lock) {
            runCatching {
                val next = transform(saved.value)
                save(next).getOrThrow()
                saved.value = next
                next
            }
        }
}

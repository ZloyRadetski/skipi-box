// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/**
 * Installs the geo files a profile's provider names and the app does not bundle: one download per link, whoever asks
 * for it and however often, in [scope] so leaving a screen does not stop it. [state] lists the downloads running
 * and the ones that failed, for the banner the app shows on top; a finished one leaves it.
 *
 * [download] fetches a link into a file, reporting its progress, and throws when it cannot (the hosts' downloader,
 * which tries through the running tunnel and directly, and retries).
 */
class GeoInstaller(
    private val library: GeoLibrary,
    private val scope: CoroutineScope,
    private val download: (url: String, target: File, onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit) -> Unit,
) {
    /** One link being installed; [failure] says why it could not be, null while it runs. */
    data class Download(
        val url: String,
        val name: String,
        val downloadedBytes: Long = 0,
        val totalBytes: Long = -1,
        val failure: String? = null,
    )

    private val mutableState = MutableStateFlow<List<Download>>(emptyList())
    val state: StateFlow<List<Download>> = mutableState.asStateFlow()

    private val running = HashMap<String, Deferred<Boolean>>()

    /** Installs every one of [urls] the library cannot serve yet. True when all of them serve now. */
    suspend fun install(urls: Collection<String>): Boolean {
        val wanted = urls.map(String::trim).filter(String::isNotEmpty).distinct()
            .filter { library.version(GeoLibrary.urlSource(it)) == null }
        if (wanted.isEmpty()) return true
        return wanted.map(::start).awaitAll().all { it }
    }

    /** Installs what the files of [profileDir] are bound to and nothing serves yet. */
    suspend fun installFor(profileDir: File): Boolean = install(library.missingUrls(profileDir))

    /** Tries every failed link again. True when all of them serve now. */
    suspend fun retry(): Boolean = install(state.value.filter { it.failure != null }.map(Download::url))

    /** Stops showing a failed link; a later install tries it again. */
    fun dismiss(url: String) = mutableState.update { downloads -> downloads.filterNot { it.url == url && it.failure != null } }

    private fun start(url: String): Deferred<Boolean> = synchronized(running) {
        running[url]?.takeIf { it.isActive }?.let { return it }
        show(Download(url, nameOf(url)))
        scope.async(Dispatchers.IO) {
            val result = runCatching { fetch(url) }
            synchronized(running) { running.remove(url) }
            result.fold(
                onSuccess = { mutableState.update { downloads -> downloads.filterNot { it.url == url } }; true },
                onFailure = { error ->
                    show(Download(url, nameOf(url), failure = error.message?.takeIf(String::isNotBlank) ?: error::class.simpleName.orEmpty()))
                    false
                },
            )
        }.also { running[url] = it }
    }

    private fun fetch(url: String) {
        val partial = File(library.downloadsDir, GeoSourceStore.keyOfUrl(url) + ".part")
        partial.parentFile.mkdirs()
        try {
            download(url, partial) { downloaded, total -> show(Download(url, nameOf(url), downloaded, total)) }
            val result = partial.inputStream().use { input -> library.save(url, input) }
            if (result is GeoSourceStore.PutResult.Rejected) error(result.reason)
        } finally {
            partial.delete()
        }
    }

    private fun show(download: Download) = mutableState.update { downloads ->
        if (downloads.any { it.url == download.url }) downloads.map { if (it.url == download.url) download else it } else downloads + download
    }

    private fun nameOf(url: String) = url.substringBefore('?').trimEnd('/').substringAfterLast('/').ifBlank { url }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.resources.runtime.JvmResourceFileDownloader
import features.resources.runtime.ResourceFileDownloadResult
import features.resources.runtime.ResourceFileValidators
import java.io.File
import java.io.OutputStream

/** [JvmResourceFileDownloader] with Desktop's proxy setting, log and file replace. */
internal class DesktopResourceFileDownloader(
    publishAtomically: (File, (OutputStream) -> Unit) -> Unit,
) {
    private val downloader = JvmResourceFileDownloader(
        publishAtomically = publishAtomically,
        onProxyFallback = {
            DesktopLogger.info("ResourceFiles", "Proxy download failed, falling back to direct connection")
        },
    )

    fun download(
        url: String,
        target: File,
        proxy: DesktopSubscriptionSocksProxy? = null,
        userAgent: String? = null,
        validators: ResourceFileValidators? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): ResourceFileDownloadResult = downloader.download(url, target, proxy?.toEndpoint(), userAgent, validators, onProgress)
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.runtime

import engine.network.SocksProxyEndpoint
import android.content.Context
import android.net.Network
import engine.network.TunnelNetworks
import java.io.File
import java.net.SocketException
import java.net.URL
import java.net.URLConnection

/** [JvmResourceFileDownloader] with Android's file replace and the VPN network for direct connections. */
internal class AndroidResourceFileDownloader(
    private val context: Context? = null,
) {
    private val downloader = JvmResourceFileDownloader(
        publishAtomically = { target, write -> writeAtomically(target, write) },
        onProxyFallback = {
            AndroidResourceFileLogger.info("Proxy download failed, falling back to direct connection")
        },
        beginRoute = { AndroidVpnRoute(TunnelNetworks.locateVpnNetwork(context)) },
    )

    fun download(
        url: String,
        target: File,
        proxy: SocksProxyEndpoint? = null,
        userAgent: String? = null,
        validators: ResourceFileValidators? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): ResourceFileDownloadResult = downloader.download(url, target, proxy, userAgent, validators, onProgress)
}

/** Prefers the VPN tunnel when it is up, and the plain network once a VPN socket fails. */
private class AndroidVpnRoute(private var network: Network?) : ResourceFileDirectRoute {
    override fun open(url: URL): URLConnection =
        network?.let { vpn -> runCatching { vpn.openConnection(url) }.getOrNull() } ?: url.openConnection()

    override fun switchAfter(error: SocketException): Boolean {
        if (network == null) return false
        AndroidResourceFileLogger.info("VPN socket binding failed ($error), falling back to direct network")
        network = null
        return true
    }
}

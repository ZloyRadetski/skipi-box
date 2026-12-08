// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

internal fun ConnectivityManager.activePhysicalNetwork(): Network? {
    val activeNetwork = activeNetwork ?: return null
    val capabilities = getNetworkCapabilities(activeNetwork) ?: return null
    return activeNetwork.takeIf {
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }
}

internal fun ConnectivityManager.linkFingerprint(network: Network?): String? {
    val properties = network?.let(::getLinkProperties) ?: return null
    return physicalLinkFingerprint(
        interfaceName = properties.interfaceName,
        addresses = properties.linkAddresses.map { link -> link.address.address },
    )
}

/** Whether the system found internet on [network]; null when it is gone or tells nothing. */
internal fun ConnectivityManager.isValidated(network: Network?): Boolean? =
    network?.let(::getNetworkCapabilities)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

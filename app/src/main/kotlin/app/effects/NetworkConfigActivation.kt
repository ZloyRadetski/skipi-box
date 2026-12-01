// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.effects

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.AppState
import features.config.networkActivatedProfileId
import features.config.withActiveTrafficConfigProfile
import features.config.withConfigProxyGroupsReflected
import features.networkautomation.policy.ObservedNetwork
import features.networkautomation.policy.ObservedNetworkTransport

/** Chooses the first explicitly configured profile for the currently active transport. */
internal fun AppState.matchingNetworkConfigId(capabilities: NetworkCapabilities): Int? {
    val transports = buildSet {
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add(ObservedNetworkTransport.WIFI)
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add(ObservedNetworkTransport.CELLULAR)
    }
    return networkActivatedProfileId(trafficConfigs, ObservedNetwork(transports))
}

/** Resolves and switches to the network-activated traffic profile matching current connectivity before starting VPN. */
internal fun AppState.resolveActiveNetworkConfig(context: Context): AppState {
    return runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching this
        val capabilities = features.networkautomation.engine.NetworkAutomationEvaluator.getActivePhysicalCapabilities(context, null)
            ?: return@runCatching this
        val matchingId = matchingNetworkConfigId(capabilities) ?: return@runCatching this
        if (activeTrafficConfigId != matchingId && trafficConfigs.any { it.id == matchingId }) {
            withActiveTrafficConfigProfile(matchingId).withConfigProxyGroupsReflected()
        } else {
            this
        }
    }.getOrElse { this }
}

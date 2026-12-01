// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import features.networkautomation.policy.NetworkAutomationPolicy
import features.networkautomation.policy.ObservedNetwork
import features.networkautomation.policy.ObservedNetworkTransport

/**
 * The profile bound to the type of [network]: the first one whose activation is on for it. Null when there is no
 * network or no profile asks for it; the current selection then stays. Hosts apply it before a VPN start.
 */
fun networkActivatedProfileId(profiles: List<TrafficConfigState>, network: ObservedNetwork?): Int? {
    val transport = when (network?.let(NetworkAutomationPolicy::preferredTransport)) {
        ObservedNetworkTransport.WIFI -> TrafficConfigNetworkTransportWifi
        ObservedNetworkTransport.CELLULAR -> TrafficConfigNetworkTransportCellular
        else -> return null
    }
    return profiles.firstOrNull { profile ->
        profile.networkActivation.enabled && profile.networkActivation.transport == transport
    }?.id
}

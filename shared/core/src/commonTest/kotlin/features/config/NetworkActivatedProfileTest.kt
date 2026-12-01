// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import features.networkautomation.policy.ObservedNetwork
import features.networkautomation.policy.ObservedNetworkTransport
import features.networkautomation.policy.ObservedNetworkTransport.CELLULAR
import features.networkautomation.policy.ObservedNetworkTransport.ETHERNET
import features.networkautomation.policy.ObservedNetworkTransport.WIFI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The profile a network asks for, as Android chooses it before a VPN start. */
class NetworkActivatedProfileTest {
    private fun profile(id: Int, transport: Int, enabled: Boolean = true) = TrafficConfigState(
        id = id,
        name = "P$id",
        rawConfig = "[Rule]\nFINAL,PROXY\n",
        networkActivation = TrafficConfigNetworkActivation(enabled = enabled, transport = transport),
    )

    private val profiles = listOf(
        profile(1, TrafficConfigNetworkTransportWifi, enabled = false),
        profile(2, TrafficConfigNetworkTransportCellular),
        profile(3, TrafficConfigNetworkTransportWifi),
        profile(4, TrafficConfigNetworkTransportWifi),
    )

    private fun on(vararg transports: ObservedNetworkTransport) =
        networkActivatedProfileId(profiles, ObservedNetwork(transports.toSet()))

    @Test
    fun theFirstEnabledProfileOfTheTransportWins() {
        assertEquals(3, on(WIFI))
        assertEquals(2, on(CELLULAR))
    }

    @Test
    fun theTransportIsTheOneTheNetworkRulesPrefer() {
        assertEquals(3, on(CELLULAR, ETHERNET, WIFI))
        assertNull(on(CELLULAR, ETHERNET))
    }

    @Test
    fun ethernetAndNoNetworkAskForNothing() {
        assertNull(on(ETHERNET))
        assertNull(networkActivatedProfileId(profiles, null))
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.config.TrafficConfigNetworkActivation
import features.config.TrafficConfigNetworkTransportWifi
import features.config.TrafficConfigState
import features.config.withSkipiSettingsInRawConfig
import features.networkautomation.model.NetworkAutomationRule
import features.networkautomation.model.NetworkRuleType
import features.networkautomation.policy.NetworkAutomationAction
import features.networkautomation.policy.ObservedNetwork
import features.networkautomation.policy.ObservedNetworkTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** A profile bound to a network type is selected on that network, as on Android. */
class DesktopNetworkProfileActivationTest {
    private fun stored(id: Int, wifi: Boolean): DesktopStoredConfig {
        val state = TrafficConfigState(
            id = id,
            name = "P$id",
            rawConfig = "[Rule]\nFINAL,PROXY\n",
            networkActivation = TrafficConfigNetworkActivation(enabled = wifi, transport = TrafficConfigNetworkTransportWifi),
        ).withSkipiSettingsInRawConfig()
        return DesktopStoredConfig(id = id, name = state.name, content = state.rawConfig)
    }

    private val library = DesktopConfigLibrary(
        selectedConfigId = 1,
        configs = listOf(stored(1, wifi = false), stored(2, wifi = true)),
        nextConfigId = 3,
    )
    private val wifi = ObservedNetwork(setOf(ObservedNetworkTransport.WIFI), "Home")

    @Test
    fun theWifiProfileIsSelectedOnWifi() {
        assertEquals(library.copy(selectedConfigId = 2), library.withNetworkActivatedProfile(wifi))
    }

    @Test
    fun theSelectionStaysWhenNoProfileAsksForTheNetwork() {
        assertSame(library, library.withNetworkActivatedProfile(null))
        assertSame(library, library.withNetworkActivatedProfile(ObservedNetwork(setOf(ObservedNetworkTransport.ETHERNET))))
        val selected = library.copy(selectedConfigId = 2)
        assertSame(selected, selected.withNetworkActivatedProfile(wifi))
    }

    @Test
    fun aRunningVpnRestartsWhenTheRuleServerStaysButTheNetworkAsksForAnotherProfile() {
        val settings = DesktopAppSettings(
            enableNetworkAutomation = true,
            networkAutomationRules = listOf(NetworkAutomationRule(type = NetworkRuleType.ANY_WIFI, targetServerId = 1)),
        )
        fun step(configs: DesktopConfigLibrary) = evaluateDesktopNetworkAutomation(
            settings = settings,
            availableServerIds = setOf(1),
            selectedServerId = 1,
            vpnRunning = true,
            previousNetworkId = "ETHERNET",
            observed = wifi,
            configs = configs,
        )

        assertEquals(NetworkAutomationAction.Restart(1), step(library).action)
        assertEquals(NetworkAutomationAction.None, step(library.copy(selectedConfigId = 2)).action)
    }
}

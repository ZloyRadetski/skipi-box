// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.networkautomation.engine

import android.Manifest
import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import app.AppState
import app.ProxyServerState
import data.AndroidAppStateStore
import features.networkautomation.model.NetworkAutomationRule
import features.networkautomation.model.NetworkRuleAction
import features.networkautomation.model.NetworkRuleType
import features.networkautomation.policy.NetworkAutomationDecision
import features.proxy.server.model.VLESS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowWifiInfo

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class NetworkAutomationMonitorWorkTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val rule = NetworkAutomationRule(
        id = "home",
        type = NetworkRuleType.SPECIFIC_WIFI,
        ssid = "Home",
        action = NetworkRuleAction.SWITCH_SERVER,
        targetServerId = 10,
    )

    @Before
    fun automationOn() {
        shadowOf(context).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        AndroidAppStateStore.get(context).update {
            it.copy(enableNetworkAutomation = true, networkAutomationRules = listOf(rule))
        }
    }

    @After
    fun cleanup() {
        AndroidAppStateStore.get(context).update {
            it.copy(enableNetworkAutomation = false, networkAutomationRules = emptyList())
        }
        scope.cancel()
    }

    @Test
    fun aRepeatedReportOfTheSameNetworkIsNotEvaluatedAgain() {
        val (monitor, callback) = observing()
        val network = ShadowNetwork.newInstance(7)
        callback.onAvailable(network)
        callback.onCapabilitiesChanged(network, wifi("Home"))
        val afterConnect = monitor.scheduledEvaluations

        callback.onCapabilitiesChanged(network, wifi("Home"))
        callback.onCapabilitiesChanged(network, wifi("Home"))
        assertEquals(afterConnect, monitor.scheduledEvaluations)

        callback.onCapabilitiesChanged(network, wifi("Home", validated = true))
        assertEquals(afterConnect + 1, monitor.scheduledEvaluations)
        callback.onLost(network)
        assertEquals(afterConnect + 2, monitor.scheduledEvaluations)
    }

    @Test
    fun theSsidDeliveredToTheCallbackIsKeptUntilItsNetworkIsLost() {
        val (monitor, callback) = observing()
        val network = ShadowNetwork.newInstance(7)
        callback.onAvailable(network)
        callback.onCapabilitiesChanged(network, wifi("Home"))
        assertEquals("Home", monitor.observedWifiSsid)

        callback.onCapabilitiesChanged(network, wifi("<unknown ssid>"))
        assertEquals("Home", monitor.observedWifiSsid)

        callback.onLost(network)
        assertEquals(null, monitor.observedWifiSsid)
    }

    @Test
    fun aKnownSsidDecidesWithoutAskingTheSystemAgain() {
        val state = AppState(
            proxyServers = listOf(
                ProxyServerState(id = 10, server = VLESS(remarks = "a", id = "u", server = "example.com", port = "443"), groupId = 0),
            ),
            enableNetworkAutomation = true,
            networkAutomationRules = listOf(rule),
        )

        val decision = NetworkAutomationEvaluator.evaluate(
            context = context,
            state = state,
            capabilities = wifi("<unknown ssid>"),
            includeWifiSsid = true,
            knownWifiSsid = "Home",
        )

        assertEquals(NetworkAutomationDecision.SwitchServer(10), decision)
    }

    private fun observing(): Pair<NetworkAutomationMonitor, ConnectivityManager.NetworkCallback> {
        val monitor = NetworkAutomationMonitor(context, AndroidAppStateStore.get(context), scope)
        monitor.refresh()
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val callbacks = shadowOf(manager).networkCallbacks
        assertTrue(callbacks.isNotEmpty())
        return monitor to callbacks.last()
    }

    private fun wifi(ssid: String, validated: Boolean = false): NetworkCapabilities {
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).apply {
            addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (validated) addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val info: WifiInfo = ShadowWifiInfo.newInstance()
            shadowOf(info).setSSID(ssid)
            setTransportInfo(info)
        }
        return capabilities
    }
}

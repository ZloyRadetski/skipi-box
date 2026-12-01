// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.config.networkActivatedProfileId
import app.skipi.app.config.toTrafficConfigState
import features.networkautomation.policy.NetworkAutomationAction
import features.networkautomation.policy.NetworkAutomationDecision
import features.networkautomation.policy.NetworkAutomationPolicy
import features.networkautomation.policy.NetworkAutomationPolicyInput
import features.networkautomation.policy.NetworkObservationPlan
import features.networkautomation.policy.NetworkReconcileInput
import features.networkautomation.policy.NetworkAutomationReconciler
import features.networkautomation.policy.ObservedNetwork
import features.networkautomation.policy.ObservedNetworkTransport
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface

/** Plain facts about one OS network adapter, independent of `java.net` for testing. */
internal data class DesktopNetworkInterface(
    val name: String,
    val displayName: String,
    val isUp: Boolean,
    val isLoopback: Boolean,
    val hasUsableAddress: Boolean,
)

private val virtualAdapterMarkers = listOf(
    "tun", "tap", "wintun", "wireguard", "docker", "veth", "virbr", "vmnet", "vboxnet", "br-", "utun",
    "hyper-v", "vethernet", "virtual", "loopback", "pseudo", "vpn", "skipi",
)

private fun DesktopNetworkInterface.isVirtual(): Boolean {
    val haystack = "$name $displayName".lowercase()
    return virtualAdapterMarkers.any { marker -> haystack.contains(marker) }
}

private fun DesktopNetworkInterface.transport(): ObservedNetworkTransport {
    val lower = name.lowercase()
    val display = displayName.lowercase()
    return when {
        lower.startsWith("wl") || lower.startsWith("wifi") || lower.startsWith("wi-fi") ||
            display.contains("wi-fi") || display.contains("wifi") || display.contains("wireless") ||
            display.contains("802.11") -> ObservedNetworkTransport.WIFI
        lower.startsWith("wwan") || lower.startsWith("ppp") || lower.startsWith("rmnet") ||
            display.contains("mobile broadband") || display.contains("cellular") -> ObservedNetworkTransport.CELLULAR
        else -> ObservedNetworkTransport.ETHERNET
    }
}

/**
 * Desktop counterpart of Android's "active physical network": only up, addressed, non-virtual
 * adapters count, and Wi-Fi is asked for its SSID only when it is actually present.
 */
internal fun observeDesktopNetwork(
    interfaces: List<DesktopNetworkInterface>,
    ssidProvider: () -> String?,
): ObservedNetwork? {
    val physical = interfaces.filter { nic -> nic.isUp && !nic.isLoopback && nic.hasUsableAddress && !nic.isVirtual() }
    if (physical.isEmpty()) return null
    val transports = physical.mapTo(linkedSetOf()) { nic -> nic.transport() }
    val ssid = if (ObservedNetworkTransport.WIFI in transports) ssidProvider() else null
    return ObservedNetwork(transports = transports, wifiSsid = ssid)
}

/** Reads the live adapters from the JVM. */
internal fun readDesktopNetworkInterfaces(): List<DesktopNetworkInterface> =
    runCatching {
        NetworkInterface.getNetworkInterfaces().toList().map { nic ->
            DesktopNetworkInterface(
                name = nic.name.orEmpty(),
                displayName = nic.displayName.orEmpty(),
                isUp = nic.isUp,
                isLoopback = nic.isLoopback,
                hasUsableAddress = nic.inetAddresses.toList().any { address ->
                    !address.isLoopbackAddress && !address.isLinkLocalAddress &&
                        (address is Inet4Address || address is Inet6Address)
                },
            )
        }
    }.getOrDefault(emptyList())

/**
 * `netsh wlan show interfaces` -> SSID of the connected interface.
 *
 * The labels and the state words are localized on non-English Windows, while the `SSID` and `BSSID` keys are not.
 * An English state is judged as before; for any other language a connected adapter is the one that reports the
 * access point it is joined to (a BSSID), which a disconnected adapter never does. (Querying wlanapi over FFM
 * would be language-free, but costs a native binding for what these two stable keys already answer.)
 */
internal fun parseNetshWlanSsid(output: String): String? {
    val lines = output.lines().map { it.trim() }
    fun value(line: String) = line.substringAfter(':', "").trim()
    val englishState = lines.firstOrNull { line -> line.substringBefore(':').trim().equals("State", ignoreCase = true) }
    val connected = if (englishState != null) {
        value(englishState).equals("connected", ignoreCase = true)
    } else {
        lines.any { line -> line.substringBefore(':').trim().endsWith("BSSID", ignoreCase = true) && value(line).isNotEmpty() }
    }
    if (!connected) return null
    return lines.firstOrNull { line -> line.substringBefore(':').trim().equals("SSID", ignoreCase = true) }
        ?.let(::value)?.takeIf(String::isNotEmpty)
}

/** `nmcli -t -f active,ssid dev wifi` -> SSID of the active access point (`\:` escapes a colon). */
internal fun parseNmcliActiveSsid(output: String): String? =
    output.lines().firstOrNull { it.startsWith("yes:") }
        ?.removePrefix("yes:")?.replace("\\:", ":")?.trim()?.takeIf(String::isNotEmpty)

/** The cached list, never a fresh scan: a rescan every poll keeps the radio busy. */
internal fun desktopWifiSsidCommand(osName: String): List<String>? = when {
    "linux" in osName.lowercase() -> listOf("nmcli", "-t", "-f", "active,ssid", "dev", "wifi", "list", "--rescan", "no")
    else -> null
}

/** `networksetup -listallhardwareports` -> the device of the Wi-Fi port ("Hardware Port: Wi-Fi" / "Device: en1"). */
internal fun parseMacWifiDevice(output: String): String? {
    val lines = output.lines().map(String::trim)
    val port = lines.indexOfFirst { line ->
        line.startsWith("Hardware Port:") && line.substringAfter(':').trim().let { name ->
            name.equals("Wi-Fi", ignoreCase = true) || name.equals("AirPort", ignoreCase = true)
        }
    }
    if (port < 0) return null
    return lines.drop(port + 1).takeWhile { it.isNotEmpty() }.firstOrNull { it.startsWith("Device:") }
        ?.substringAfter(':')?.trim()?.takeIf(String::isNotEmpty)
}

private fun runCommand(vararg command: String): String? =
    runProcessWithTimeout(command.toList(), kotlin.time.Duration.parse("5s")).getOrNull()

/** Current Wi-Fi name via the OS tools (Windows `netsh`, Linux `nmcli`, macOS `networksetup`); null when unavailable. */
internal fun readDesktopWifiSsid(): String? {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    return when {
        "win" in os -> runCommand("netsh", "wlan", "show", "interfaces")?.let(::parseNetshWlanSsid)
        "linux" in os -> desktopWifiSsidCommand(os)?.let { command -> runCommand(*command.toTypedArray()) }?.let(::parseNmcliActiveSsid)
        "mac" in os -> {
            // Wi-Fi is not always en0 (en1 when en0 is Ethernet or Thunderbolt).
            val device = runCommand("/usr/sbin/networksetup", "-listallhardwareports")?.let(::parseMacWifiDevice) ?: "en0"
            runCommand("/usr/sbin/networksetup", "-getairportnetwork", device)?.let(::parseMacWifiSsid)
        }
        else -> null
    }
}

internal fun desktopNetworkObservationPlan(settings: DesktopAppSettings): NetworkObservationPlan =
    NetworkAutomationPolicy.observationPlan(
        networkAutomationEnabled = settings.enableNetworkAutomation,
        onDemandVpnEnabled = settings.enableOnDemandVpn,
        rules = settings.networkAutomationRules,
    )

/** The library with the profile [network] asks for selected; the same instance when nothing changes. */
internal fun DesktopConfigLibrary.withNetworkActivatedProfile(network: ObservedNetwork?): DesktopConfigLibrary {
    val id = networkActivatedProfileId(configs.map { config -> config.toTrafficConfigState() }, network)
    return if (id == null || id == selectedConfigId) this else DesktopConfigLibraries.select(this, id)
}

/** The network as it is now, without the Wi-Fi name, which choosing a profile does not need. */
internal fun currentDesktopNetwork(): ObservedNetwork? =
    observeDesktopNetwork(readDesktopNetworkInterfaces(), ssidProvider = { null })

internal data class DesktopNetworkAutomationStep(val networkId: String, val action: NetworkAutomationAction)

/** One poll of Android's automation: policy picks the rule action, the reconciler turns it into a VPN command. */
internal fun evaluateDesktopNetworkAutomation(
    settings: DesktopAppSettings,
    availableServerIds: Set<Int>,
    selectedServerId: Int?,
    vpnRunning: Boolean,
    previousNetworkId: String?,
    observed: ObservedNetwork?,
    configs: DesktopConfigLibrary = DesktopConfigLibrary(),
): DesktopNetworkAutomationStep {
    val networkId = NetworkAutomationPolicy.networkIdentifier(observed)
    val decision = NetworkAutomationPolicy.evaluate(
        NetworkAutomationPolicyInput(
            networkAutomationEnabled = settings.enableNetworkAutomation,
            onDemandVpnEnabled = settings.enableOnDemandVpn,
            rules = settings.networkAutomationRules.filter { it.enabled },
            network = observed,
            availableServerIds = availableServerIds,
        ),
    )
    val action = NetworkAutomationReconciler.reconcile(
        NetworkReconcileInput(
            networkAutomationEnabled = settings.enableNetworkAutomation,
            onDemandVpnEnabled = settings.enableOnDemandVpn,
            previousNetworkId = previousNetworkId,
            currentNetworkId = networkId,
            vpnRunning = vpnRunning,
            decision = decision,
            selectedServerId = selectedServerId,
            // As on Android, only a rule that names a server brings the network's profile along.
            activeProfileChangeNeeded = decision is NetworkAutomationDecision.SwitchServer &&
                configs.withNetworkActivatedProfile(observed) !== configs,
        ),
    )
    return DesktopNetworkAutomationStep(networkId, action)
}

/** `networksetup -getairportnetwork`: "Current Wi-Fi Network: <name>", or a sentence when not associated. */
internal fun parseMacWifiSsid(output: String): String? =
    output.lineSequence().map(String::trim).firstOrNull { it.startsWith("Current Wi-Fi Network:") }
        ?.substringAfter(':')?.trim()?.takeIf(String::isNotEmpty)

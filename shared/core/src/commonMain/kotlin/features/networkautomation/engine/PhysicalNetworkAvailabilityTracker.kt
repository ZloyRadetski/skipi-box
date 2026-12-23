// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.networkautomation.engine

/**
 * Tracks the physical networks reported as available by the active
 * ConnectivityManager callback. It deliberately does not rely on a
 * synchronous ConnectivityManager snapshot, which can briefly be stale after
 * every network has been lost.
 */
class PhysicalNetworkAvailabilityTracker<T> {
    private val lock = Any()
    private val availableNetworks = mutableSetOf<T>()
    private val observations = LinkedHashMap<T, Observation>()

    fun markAvailable(network: T) {
        synchronized(lock) {
            availableNetworks += network
        }
    }

    fun markLost(network: T) {
        synchronized(lock) {
            availableNetworks -= network
            observations -= network
        }
    }

    /**
     * Remembers what was last reported about [network] and returns whether rules must be evaluated again: false
     * when nothing they depend on changed. [facts] is the platform's summary of it. A report without a
     * [wifiSsid] keeps the one already known, as a network never moves to another Wi-Fi.
     */
    fun recordObservation(network: T, facts: String, isWifi: Boolean, wifiSsid: String?): Boolean = synchronized(lock) {
        val previous = observations.remove(network)
        val next = Observation(facts, isWifi, wifiSsid ?: previous?.wifiSsid)
        observations[network] = next
        next != previous
    }

    /**
     * The Wi-Fi name delivered with the reports. Null when it is unknown, or when two Wi-Fi networks overlap under
     * different names: only the system can tell then which one is in use.
     */
    fun wifiSsid(): String? = synchronized(lock) {
        observations.values.filter { it.isWifi }.map { it.wifiSsid }.distinct().singleOrNull()
    }

    fun hasAvailableNetwork(): Boolean = synchronized(lock) {
        availableNetworks.isNotEmpty()
    }

    fun clear() {
        synchronized(lock) {
            availableNetworks.clear()
            observations.clear()
        }
    }

    private data class Observation(val facts: String, val isWifi: Boolean, val wifiSsid: String?)
}

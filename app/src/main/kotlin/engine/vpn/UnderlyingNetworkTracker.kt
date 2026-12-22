// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.vpn

/**
 * Remembers which physical network the system was told the tunnel runs over. Capability callbacks (signal strength
 * among them) come every few seconds on a moving phone, and each one told the system the same network again.
 */
internal class UnderlyingNetworkTracker<T> {
    private var known = false
    private var current: T? = null

    /** Calls [tell] only when [network] differs from the last accepted one; [tell] returns whether it was accepted. */
    @Synchronized
    fun update(network: T?, tell: (T?) -> Boolean) {
        if (known && current == network) return
        known = tell(network)
        current = network
    }

    /** A new tunnel starts with nothing told. */
    @Synchronized
    fun reset() {
        known = false
        current = null
    }
}

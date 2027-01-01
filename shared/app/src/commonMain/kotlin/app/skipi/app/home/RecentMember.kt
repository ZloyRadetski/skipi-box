// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

/**
 * The member of the selected balancer to name beside it, from the connections as they come. A balancer may share its
 * connections between two servers, so the named one stays as long as it still gets some of the last [window].
 */
class RecentMember(private val window: Int = 8) {
    private val recent = ArrayDeque<String>()

    var name: String? = null
        private set

    fun record(member: String) {
        recent.addLast(member)
        if (recent.size > window) recent.removeFirst()
        if (name !in recent) name = member
    }

    fun clear() {
        recent.clear()
        name = null
    }
}

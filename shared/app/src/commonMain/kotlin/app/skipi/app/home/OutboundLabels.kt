// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import engine.xray.XrayTags

/**
 * Names the outbound tags of one session for the connection log. The planner tags the selected server
 * `proxy`, any other routed server by its id, a balancer by the tag of its target and its members
 * `<balancer>-policy-<id>`; Xray reports the member it picked, so a balancer reads "Group - Server".
 *
 * [serverNames] maps a server id to its name and [selectedName] is the name of the selected server.
 * A tag that is not known stays as Core reported it, and plain `proxy` stays `proxy`.
 */
data class OutboundLabels(
    val serverNames: Map<Int, String>,
    val selectedName: String?,
    /** Names the selected raw server's provider gave to the servers inside it, by outbound tag. */
    val memberNames: Map<String, String> = emptyMap(),
) {
    fun label(tag: String): String {
        memberNames[tag]?.let { member -> return listOfNotNull(selectedName, member).joinToString(" - ") }
        // A profile group: `shadowrocket-group:<Name>`, its members `shadowrocket-group:<Name>-policy-<id>`.
        ShadowrocketGroupMemberTag.matchEntire(tag)?.let { match ->
            val server = serverNames[match.groupValues[2].toIntOrNull()] ?: return tag
            return "${match.groupValues[1]} - $server"
        }
        if (tag.startsWith(ShadowrocketGroupPrefix)) {
            return tag.removePrefix(ShadowrocketGroupPrefix).ifBlank { tag }
        }
        val member = MemberTag.matchEntire(tag)
        if (member != null) {
            val group = groupName(member.groupValues[1]) ?: return tag
            val server = serverNames[member.groupValues[2].toIntOrNull()] ?: return tag
            return "$group - $server"
        }
        if (tag == XrayTags.PROXY) return tag
        return tag.toIntOrNull()?.let(serverNames::get)?.takeIf(String::isNotBlank) ?: tag
    }

    /** The member of the selected server behind [tag]: of its balancer, or named by the provider of a raw one. */
    fun selectedMember(tag: String): String? = memberNames[tag]
        ?: MemberTag.matchEntire(tag)?.takeIf { it.groupValues[1] == XrayTags.PROXY }
            ?.let { match -> serverNames[match.groupValues[2].toIntOrNull()] }

    private fun groupName(tag: String): String? =
        if (tag == XrayTags.PROXY) selectedName else tag.toIntOrNull()?.let(serverNames::get)

    private companion object {
        const val ShadowrocketGroupPrefix = "shadowrocket-group:"
        val ShadowrocketGroupMemberTag = Regex("""shadowrocket-group:(.+)-policy-(\d+)""")
        val MemberTag = Regex("""(.+)-policy-(\d+)""")
    }
}

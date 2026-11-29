// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

/**
 * The whole-group and name-filter membership rules of one strategy group, shared by member resolution and the
 * Home card count. Picked members, and which servers can be members at all, are the caller's concern.
 */
class StrategyGroupMemberMatcher(strategyGroup: StrategyGroup) {
    val wholeGroupIds: Set<Int> = strategyGroup.effectiveWholeGroupIds().toSet()
    private val filter = strategyGroup.filter
    private val filterGroupIds = strategyGroup.effectiveFilterGroupIds().toSet()
    private val regex = filter.takeIf(String::isNotBlank)?.let { runCatching { Regex(it) }.getOrNull() }

    val hasFilter: Boolean get() = filter.isNotBlank()

    fun matchesWholeGroup(groupId: Int?): Boolean = groupId in wholeGroupIds

    /**
     * Whether the name filter selects a server. A filter that is not a valid regex is looked for as
     * case-sensitive text. [remarks] is read only when the filter looks at the group, as it can be costly.
     */
    fun matchesFilter(groupId: Int?, remarks: () -> String): Boolean {
        if (!hasFilter) return false
        if (filterGroupIds.isNotEmpty() && groupId !in filterGroupIds) return false
        val name = remarks()
        return regex?.containsMatchIn(name) ?: name.contains(filter)
    }
}

/** A server reduced to what the membership check of a strategy group reads. */
interface StrategyGroupMemberCandidate {
    val id: Int
    val groupId: Int?
    val remarks: String
    val strategyGroup: StrategyGroup?
}

/** Checks whether [memberId] is an effective member of this group, directly or through a picked group. */
fun StrategyGroup.containsMember(
    memberId: Int,
    allServers: List<StrategyGroupMemberCandidate>,
    visitingStrategyGroupIds: Set<Int> = emptySet(),
): Boolean {
    // Reversed, so that of two candidates with one ID the first wins.
    val serversById = allServers.asReversed().associateBy(StrategyGroupMemberCandidate::id)
    return containsMember(memberId, serversById, visitingStrategyGroupIds)
}

private fun StrategyGroup.containsMember(
    memberId: Int,
    serversById: Map<Int, StrategyGroupMemberCandidate>,
    visitingStrategyGroupIds: Set<Int>,
): Boolean {
    // Picked servers, whole groups and filter matches add up, as in the member resolver.
    if (memberId in proxyServerIds) return true
    for (id in proxyServerIds) {
        val group = serversById[id]?.strategyGroup
        if (group != null && id !in visitingStrategyGroupIds) {
            if (group.containsMember(memberId, serversById, visitingStrategyGroupIds + id)) return true
        }
    }
    val target = serversById[memberId] ?: return false
    val matcher = StrategyGroupMemberMatcher(this)
    return matcher.matchesWholeGroup(target.groupId) || matcher.matchesFilter(target.groupId) { target.remarks }
}

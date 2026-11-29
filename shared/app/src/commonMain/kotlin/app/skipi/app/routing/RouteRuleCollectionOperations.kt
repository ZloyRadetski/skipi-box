// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.routing

import features.routing.model.RouteRule

data class RouteRuleUpsertResult(
    val rules: List<RouteRule>,
    val nextRouteRuleId: Int,
)

/** Inserts a route rule at the end or replaces matching IDs without changing row order. */
fun upsertRouteRule(
    rules: List<RouteRule>,
    nextRouteRuleId: Int,
    rule: RouteRule,
): RouteRuleUpsertResult {
    val exists = rules.any { it.id == rule.id }
    return RouteRuleUpsertResult(
        rules = if (exists) {
            rules.map { current -> if (current.id == rule.id) rule else current }
        } else {
            rules + rule
        },
        nextRouteRuleId = if (exists) nextRouteRuleId else maxOf(nextRouteRuleId, rule.id + 1),
    )
}

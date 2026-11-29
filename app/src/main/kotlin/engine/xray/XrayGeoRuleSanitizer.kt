// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import features.logs.AppLog
import java.io.File

internal object XrayGeoRuleSanitizer {
    private const val LogTag = "XrayGeoRuleSanitizer"

    fun isDomainRuleValid(rule: String, dataDir: String?): Boolean = validator(dataDir).isDomainRuleValid(rule)

    fun isIpRuleValid(rule: String, dataDir: String?): Boolean = validator(dataDir).isIpRuleValid(rule)

    fun filterValidDomainRules(rules: List<String>, dataDir: String?): List<String> =
        validator(dataDir).filterValidDomainRules(rules)

    fun filterValidIpRules(rules: List<String>, dataDir: String?): List<String> =
        validator(dataDir).filterValidIpRules(rules)

    private fun validator(dataDir: String?): XrayResourceRoutingRuleValidator {
        val hasResourceTag = dataDir?.takeIf(String::isNotBlank)?.let { directory ->
            fileSystemXrayResourceTagLookup(File(directory)) { warning -> AppLog.warn(LogTag, warning) }
        }
        return XrayResourceRoutingRuleValidator(
            hasResourceTag = hasResourceTag,
            onInvalidIpRule = { rule ->
                AppLog.warn(LogTag, "Invalid IP/CIDR rule '$rule', skipping rule to prevent Xray crash")
            },
        )
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import features.proxy.server.model.StrategyGroupDisplayMode

/**
 * A deliberately lossless, small parser for Shadowrocket's INI-like format.
 *
 * The original text remains the source of truth.  This model is used by the
 * Material editor for the sections SKIPI can apply and, importantly, leaves
 * unsupported blocks such as [MITM] and [Script] untouched on save.
 */
data class ShadowrocketConfigAnalysis(
    val sections: Map<String, List<String>>,
    val general: Map<String, String>,
    val rules: List<ShadowrocketRule>,
    val proxyGroups: List<ShadowrocketPolicyGroup>,
    val unsupportedSections: Set<String>,
    val diagnostics: List<ShadowrocketConfigDiagnostic>,
)

/**
 * A [Proxy Group] entry that selects existing SKIPI servers by their display
 * name.  Unlike Shadowrocket, SKIPI deliberately keeps endpoints in the
 * subscription/manual-server list rather than copying them into a profile.
 */
data class ShadowrocketPolicyGroup(
    val lineNumber: Int,
    val name: String,
    val type: String,
    val members: List<String>,
    val url: String = "",
    val intervalSeconds: Int? = null,
    val timeoutSeconds: Int? = null,
    /** SKIPI extension: display policy for proxy groups tab on home screen. */
    val displayMode: String = StrategyGroupDisplayMode.NEVER,
    val showInAutoBalancerList: Boolean = displayMode != StrategyGroupDisplayMode.NEVER,
    /** SKIPI extension: use the faster burst observatory for health checks. */
    val enableBurstProbe: Boolean = false,
    /** SKIPI extension: maximum latency difference allowed before switching. */
    val raw: String = "",
) {
    val outboundTag: String
        get() = ShadowrocketPolicyGroupTagPrefix + name
}

const val ShadowrocketPolicyGroupTagPrefix = "shadowrocket-group:"

data class ShadowrocketRule(
    val lineNumber: Int,
    val type: String,
    val value: String,
    val policy: String,
    val option: String? = null,
    val raw: String,
    /** Set for OR / AND rules; [value] then holds the serialised body, so [toShadowrocketLine] still round-trips. */
    val condition: ShadowrocketCondition.Group? = null,
    /** Name of the rule, written after ` // ` at the end of its line; empty when the rule has none. */
    val remarks: String = "",
) {
    val isFinal: Boolean
        get() = type.equals("FINAL", ignoreCase = true)

    /** A rule switched off in the table: it stays in the profile in its place but does not route anything. */
    val isDisabled: Boolean
        get() = option.orEmpty().split(',').any { it.trim().equals(DisabledRuleOption, ignoreCase = true) }
}

/**
 * Marks a rule that is switched off. In [ShadowrocketRule.option] it stands for the state; in the profile the whole
 * line is written as a `# skipi-disabled:` comment, so other clients never apply it. Older profiles hold it as an
 * option after the policy, which is still read.
 */
const val DisabledRuleOption = "skipi-disabled"

/** The line of this rule with [DisabledRuleOption] added or removed, its other options and its name kept. */
fun ShadowrocketRule.withDisabled(disabled: Boolean): String {
    val others = option.orEmpty().split(',').map(String::trim)
        .filter { it.isNotEmpty() && !it.equals(DisabledRuleOption, ignoreCase = true) }
    val updated = (others + listOfNotNull(DisabledRuleOption.takeIf { disabled })).joinToString(", ")
    return copy(option = updated.takeIf(String::isNotBlank)).toShadowrocketLine()
}

data class ShadowrocketConfigDiagnostic(
    val lineNumber: Int,
    /** For logs and errors that leave the app; the screen names [kind] in the user's language. */
    val message: String,
    val severity: ShadowrocketConfigDiagnosticSeverity,
    val kind: ShadowrocketConfigDiagnosticKind,
)

/** Which problem a diagnostic reports. */
enum class ShadowrocketConfigDiagnosticKind {
    InvalidGeneralSetting,
    UnparsedRule,
    UnparsedProxyGroup,
    DuplicateFinalRule,
    FinalRuleNotLast,
}

enum class ShadowrocketConfigDiagnosticSeverity {
    Warning,
    Error,
}

val ShadowrocketUnsupportedAndroidSections = setOf(
    "mitm",
    "script",
    "header rewrite",
)

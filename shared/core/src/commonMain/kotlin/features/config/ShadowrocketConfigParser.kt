// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import features.proxy.server.model.StrategyGroupDisplayMode

private const val MaxAnalysisCacheEntries = 16
private val analysisCache = object : LinkedHashMap<Int, Pair<String, ShadowrocketConfigAnalysis>>(MaxAnalysisCacheEntries, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Pair<String, ShadowrocketConfigAnalysis>>?): Boolean {
        return size > MaxAnalysisCacheEntries
    }
}
private val analysisCacheLock = Any()

fun String.analyzeShadowrocketConfig(): ShadowrocketConfigAnalysis {
    val key = hashCode()
    synchronized(analysisCacheLock) {
        val cached = analysisCache[key]
        if (cached != null && cached.first == this) {
            return cached.second
        }
    }
    val analysis = parseShadowrocketConfig(this)
    synchronized(analysisCacheLock) {
        analysisCache[key] = this to analysis
    }
    return analysis
}

private fun parseShadowrocketConfig(rawText: String): ShadowrocketConfigAnalysis {
    val sections = linkedMapOf<String, MutableList<String>>()
    val general = linkedMapOf<String, String>()
    val rules = mutableListOf<ShadowrocketRule>()
    val proxyGroups = mutableListOf<ShadowrocketPolicyGroup>()
    val diagnostics = mutableListOf<ShadowrocketConfigDiagnostic>()
    var activeSection = ""

    rawText.lineSequence().forEachIndexed { index, line ->
        val lineNumber = index + 1
        val trimmed = line.trim()
        if (trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length > 2) {
            activeSection = trimmed.substring(1, trimmed.length - 1).trim()
            sections.getOrPut(activeSection.lowercase()) { mutableListOf() }
            return@forEachIndexed
        }

        if (activeSection.isBlank()) return@forEachIndexed
        sections.getOrPut(activeSection.lowercase()) { mutableListOf() }.add(line)
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(";")) {
            if (activeSection.equals("rule", ignoreCase = true)) {
                parseDisabledRuleComment(lineNumber, trimmed, line)?.let(rules::add)
            }
            return@forEachIndexed
        }

        when (activeSection.lowercase()) {
            "general" -> parseGeneralLine(trimmed)?.let { (key, value) ->
                general[key.lowercase()] = value
            } ?: diagnostics.add(
                ShadowrocketConfigDiagnostic(
                    lineNumber = lineNumber,
                    message = "Expected a Shadowrocket general setting: key = value",
                    severity = ShadowrocketConfigDiagnosticSeverity.Warning,
                    kind = ShadowrocketConfigDiagnosticKind.InvalidGeneralSetting,
                ),
            )

            "rule" -> parseRuleLine(lineNumber, trimmed, line)?.let(rules::add)
                ?: diagnostics.add(
                    ShadowrocketConfigDiagnostic(
                        lineNumber = lineNumber,
                        message = "Rule could not be parsed and will be preserved as text",
                        severity = ShadowrocketConfigDiagnosticSeverity.Warning,
                        kind = ShadowrocketConfigDiagnosticKind.UnparsedRule,
                ),
            )

            "proxy group" -> parseProxyGroupLine(lineNumber, trimmed, line)?.let(proxyGroups::add)
                ?: diagnostics.add(
                    ShadowrocketConfigDiagnostic(
                        lineNumber = lineNumber,
                        message = "Proxy Group could not be parsed and will be preserved as text",
                        severity = ShadowrocketConfigDiagnosticSeverity.Warning,
                        kind = ShadowrocketConfigDiagnosticKind.UnparsedProxyGroup,
                    ),
                )
        }
    }

    val finalRules = rules.filter(ShadowrocketRule::isFinal)
    if (finalRules.size > 1) {
        finalRules.drop(1).forEach { rule ->
            diagnostics += ShadowrocketConfigDiagnostic(
                lineNumber = rule.lineNumber,
                message = "Only one FINAL rule is allowed",
                severity = ShadowrocketConfigDiagnosticSeverity.Error,
                kind = ShadowrocketConfigDiagnosticKind.DuplicateFinalRule,
            )
        }
    }
    finalRules.firstOrNull()?.let { rule ->
        if (rules.lastOrNull() != rule) {
            diagnostics += ShadowrocketConfigDiagnostic(
                lineNumber = rule.lineNumber,
                message = "FINAL should be the last routing rule",
                severity = ShadowrocketConfigDiagnosticSeverity.Warning,
                kind = ShadowrocketConfigDiagnosticKind.FinalRuleNotLast,
            )
        }
    }

    return ShadowrocketConfigAnalysis(
        sections = sections.mapValues { (_, lines) -> lines.toList() },
        general = general,
        rules = rules,
        proxyGroups = proxyGroups,
        unsupportedSections = sections.keys.intersect(ShadowrocketUnsupportedAndroidSections),
        diagnostics = diagnostics,
    )
}

/** The section name of a `[Name]` header line, or null for any other line (a bare "Rule" is not a header). */
internal fun String.shadowrocketSectionHeaderNameOrNull(): String? {
    val trimmed = trim()
    if (trimmed.length <= 2 || !trimmed.startsWith('[') || !trimmed.endsWith(']')) return null
    return trimmed.substring(1, trimmed.length - 1)
}

internal fun parseGeneralLine(line: String): Pair<String, String>? {
    val separatorIndex = line.indexOf('=')
    if (separatorIndex <= 0) return null
    val key = line.substring(0, separatorIndex).trim()
    val value = line.substring(separatorIndex + 1).trim()
    return key.takeIf(String::isNotEmpty)?.let { it to value }
}

private val DisabledRuleComment = Regex("""^[#;]\s*$DisabledRuleOption\s*:\s*(.+)$""", RegexOption.IGNORE_CASE)

/** A rule switched off by being commented out with the SKIPI marker; any other comment is not a rule. */
private fun parseDisabledRuleComment(lineNumber: Int, trimmed: String, raw: String): ShadowrocketRule? {
    val body = DisabledRuleComment.find(trimmed)?.groupValues?.get(1) ?: return null
    val rule = parseRuleLine(lineNumber, body.trim(), raw) ?: return null
    if (rule.isDisabled) return rule
    return rule.copy(option = listOfNotNull(rule.option, DisabledRuleOption).joinToString(", "))
}

private fun parseRuleLine(
    lineNumber: Int,
    fullLine: String,
    raw: String,
): ShadowrocketRule? {
    val remarksIndex = fullLine.indexOf(" //")
    val line = if (remarksIndex >= 0) fullLine.substring(0, remarksIndex).trim() else fullLine
    val remarks = if (remarksIndex >= 0) fullLine.substring(remarksIndex + 3).trim() else ""
    return parseRuleBody(lineNumber, line, raw)?.copy(remarks = remarks)
}

private fun parseRuleBody(
    lineNumber: Int,
    line: String,
    raw: String,
): ShadowrocketRule? {
    val parts = line.split(',').map(String::trim)
    if (parts.size < 2) return null
    val type = parts.first().uppercase()
    // NOT cannot be routed (Xray has no inversion); it stays as preserved text instead of a mangled rule.
    if (type == "NOT") return null
    if (type == "OR" || type == "AND") {
        val logical = parseShadowrocketLogicalRule(line) ?: return null
        return ShadowrocketRule(
            lineNumber = lineNumber,
            type = type,
            value = logical.group.toBodyText(),
            policy = logical.policy,
            option = logical.option,
            raw = raw,
            condition = logical.group,
        )
    }
    if (type == "FINAL") {
        val policy = parts.getOrNull(1).orEmpty()
        return policy.takeIf(String::isNotEmpty)?.let {
            ShadowrocketRule(
                lineNumber = lineNumber,
                type = type,
                value = "",
                policy = it,
                option = parts.drop(2).joinToString(", ").takeIf(String::isNotBlank),
                raw = raw,
            )
        }
    }
    if (parts.size < 3) return null
    return ShadowrocketRule(
        lineNumber = lineNumber,
        type = type,
        value = parts[1],
        policy = parts[2],
        option = parts.drop(3).joinToString(", ").takeIf(String::isNotBlank),
        raw = raw,
    )
}

private fun parseProxyGroupLine(
    lineNumber: Int,
    line: String,
    raw: String,
): ShadowrocketPolicyGroup? {
    val separator = line.indexOf('=')
    if (separator <= 0) return null
    val name = line.substring(0, separator).trim()
    val values = line.substring(separator + 1)
        .split(',')
        .map(String::trim)
        .filter(String::isNotEmpty)
    val type = values.firstOrNull().orEmpty()
    if (name.isBlank() || type.isBlank()) return null
    val options = values.drop(1).filter { value -> '=' in value }
        .associate { value ->
            value.substringBefore('=').trim().lowercase() to value.substringAfter('=').trim()
        }
    val displayOpt = options["skipi-display"]?.trim()?.lowercase()
    val showOnHomeLegacy = options["skipi-show-on-home"]
        ?.trim()
        ?.lowercase() in setOf("true", "yes", "1")
    val displayMode = when (displayOpt) {
        StrategyGroupDisplayMode.NEVER -> StrategyGroupDisplayMode.NEVER
        StrategyGroupDisplayMode.ALWAYS -> StrategyGroupDisplayMode.ALWAYS
        StrategyGroupDisplayMode.ACTIVE_CONFIG, "only_active_config", "active" -> StrategyGroupDisplayMode.ACTIVE_CONFIG
        else -> if (showOnHomeLegacy) StrategyGroupDisplayMode.ALWAYS else StrategyGroupDisplayMode.NEVER
    }
    val burstProbeEnabled = options["skipi-burst-probe"]
        ?.trim()
        ?.lowercase()
        ?.let { value -> value in setOf("true", "yes", "1") }
        ?: true
    val timeoutSeconds = options["timeout"]?.toIntOrNull()?.takeIf { it in 1..30 }
        ?: options["skipi-timeout"]?.removeSuffix("s")?.toIntOrNull()?.takeIf { it in 1..30 }
    return ShadowrocketPolicyGroup(
        lineNumber = lineNumber,
        name = name,
        type = type.lowercase(),
        members = values.drop(1)
            .filterNot { value -> '=' in value }
            .map { it.trim().removeSurrounding("\"").removeSurrounding("'").trim() }
            .filter(String::isNotEmpty),
        url = options["url"].orEmpty(),
        intervalSeconds = options["interval"]?.toIntOrNull()?.takeIf { it > 0 },
        timeoutSeconds = timeoutSeconds,
        displayMode = displayMode,
        enableBurstProbe = burstProbeEnabled,
        raw = raw,
    )
}

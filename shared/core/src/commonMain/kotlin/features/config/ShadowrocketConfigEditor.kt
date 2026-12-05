// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

/** Updates one [General] key while keeping every unrelated line and section intact. */
fun String.withShadowrocketGeneralValue(
    key: String,
    value: String,
): String {
    val targetKey = key.asSingleProfileLine().trim().lowercase()
    require(targetKey.isNotEmpty()) { "General key must not be blank" }
    val sourceLines = lines().toMutableList()
    var generalHeaderIndex = -1
    var sectionEndIndex = sourceLines.size
    var existingValueIndex = -1

    sourceLines.forEachIndexed { index, line ->
        val header = line.trim().takeIf { it.startsWith("[") && it.endsWith("]") }
            ?.substring(1, line.trim().length - 1)
            ?.trim()
            ?.lowercase()
        if (header == "general") {
            generalHeaderIndex = index
            return@forEachIndexed
        }
        if (generalHeaderIndex >= 0 && header != null && sectionEndIndex == sourceLines.size) {
            sectionEndIndex = index
        }
        if (generalHeaderIndex >= 0 && index > generalHeaderIndex && index < sectionEndIndex) {
            val parsed = parseGeneralLine(line.trim())
            if (parsed?.first?.lowercase() == targetKey) existingValueIndex = index
        }
    }

    val replacement = "$key = $value".asSingleProfileLine()
    when {
        existingValueIndex >= 0 -> sourceLines[existingValueIndex] = replacement
        generalHeaderIndex >= 0 -> sourceLines.add(sectionEndIndex, replacement)
        else -> {
            if (sourceLines.isNotEmpty() && sourceLines.last().isNotBlank()) sourceLines += ""
            sourceLines += "[General]"
            sourceLines += replacement
        }
    }
    return sourceLines.joinToString("\n").trimEnd() + "\n"
}

/** Replaces one complete INI section while preserving every other section verbatim. */
fun String.withShadowrocketSectionLines(
    sectionName: String,
    replacementLines: List<String>,
): String {
    val normalizedSectionName = sectionName.asSingleProfileLine().trim()
    require(normalizedSectionName.isNotEmpty()) { "Section name must not be blank" }
    val addedLines = replacementLines.map(String::asSingleProfileLine)
    val sourceLines = lines().toMutableList()
    val headerIndex = sourceLines.indexOfFirst { line ->
        line.shadowrocketSectionHeaderNameOrNull().equals(normalizedSectionName, ignoreCase = true)
    }
    if (headerIndex >= 0) {
        val nextHeaderIndex = sourceLines.drop(headerIndex + 1)
            .indexOfFirst { line ->
                val trimmed = line.trim()
                trimmed.startsWith("[") && trimmed.endsWith("]")
            }
            .let { offset -> if (offset < 0) sourceLines.size else headerIndex + 1 + offset }
        sourceLines.subList(headerIndex + 1, nextHeaderIndex).clear()
        sourceLines.addAll(headerIndex + 1, addedLines)
    } else {
        if (sourceLines.isNotEmpty() && sourceLines.last().isNotBlank()) sourceLines += ""
        sourceLines += "[$normalizedSectionName]"
        sourceLines.addAll(addedLines)
    }
    return sourceLines.joinToString("\n").trimEnd() + "\n"
}

/**
 * Reads the effective value of a simple `key = value` entry from any
 * Shadowrocket-compatible section. When the key occurs more than once, the
 * final occurrence wins, matching the way SKIPI reads portable `[SKIPI]`
 * metadata.
 */
fun String.shadowrocketSectionValue(sectionName: String, key: String): String? {
    val normalizedSectionName = sectionName.trim().lowercase()
    val normalizedKey = key.trim().lowercase()
    require(normalizedSectionName.isNotEmpty()) { "Section name must not be blank" }
    require(normalizedKey.isNotEmpty()) { "Section key must not be blank" }

    return analyzeShadowrocketConfig().sections[normalizedSectionName]
        .orEmpty()
        .asReversed()
        .firstNotNullOfOrNull { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith('#') || trimmed.startsWith(';')) return@firstNotNullOfOrNull null
            val separatorIndex = trimmed.indexOf('=')
            if (separatorIndex <= 0 || trimmed.substring(0, separatorIndex).trim().lowercase() != normalizedKey) {
                null
            } else {
                trimmed.substring(separatorIndex + 1).trim()
            }
        }
}

/**
 * Updates one `key = value` entry in an arbitrary section while preserving
 * every unrelated line, comment and section. This is intentionally separate
 * from [withShadowrocketSectionLines] for portable `[SKIPI]` metadata: a
 * desktop client must not discard Android-only settings when it changes the
 * profile name or its update URL.
 */
fun String.withShadowrocketSectionValue(
    sectionName: String,
    key: String,
    value: String,
): String {
    val normalizedSectionName = sectionName.asSingleProfileLine().trim()
    val normalizedKey = key.asSingleProfileLine().trim().lowercase()
    require(normalizedSectionName.isNotEmpty()) { "Section name must not be blank" }
    require(normalizedKey.isNotEmpty()) { "Section key must not be blank" }

    val sourceLines = lines().toMutableList()
    val headerIndex = sourceLines.indexOfFirst { line ->
        val trimmed = line.trim()
        trimmed.startsWith('[') && trimmed.endsWith(']') &&
            trimmed.substring(1, trimmed.length - 1).trim().equals(normalizedSectionName, ignoreCase = true)
    }
    val replacement = "$key = $value".asSingleProfileLine()

    if (headerIndex < 0) {
        if (sourceLines.isNotEmpty() && sourceLines.last().isNotBlank()) sourceLines += ""
        sourceLines += "[$normalizedSectionName]"
        sourceLines += replacement
        return sourceLines.joinToString("\n").trimEnd() + "\n"
    }

    val sectionEndIndex = sourceLines.drop(headerIndex + 1)
        .indexOfFirst { line ->
            val trimmed = line.trim()
            trimmed.startsWith('[') && trimmed.endsWith(']')
        }
        .let { offset -> if (offset < 0) sourceLines.size else headerIndex + 1 + offset }
    val existingValueIndex = (headerIndex + 1 until sectionEndIndex)
        .lastOrNull { index ->
            val trimmed = sourceLines[index].trim()
            if (trimmed.isEmpty() || trimmed.startsWith('#') || trimmed.startsWith(';')) false
            else {
                val separatorIndex = trimmed.indexOf('=')
                separatorIndex > 0 && trimmed.substring(0, separatorIndex).trim().equals(normalizedKey, ignoreCase = true)
            }
        }

    if (existingValueIndex == null) sourceLines.add(sectionEndIndex, replacement)
    else sourceLines[existingValueIndex] = replacement
    return sourceLines.joinToString("\n").trimEnd() + "\n"
}

/** Replaces exactly one parsed rule line and deliberately keeps surrounding comments untouched. */
fun String.withShadowrocketRuleLine(
    lineNumber: Int,
    replacement: String,
): String {
    val sourceLines = lines().toMutableList()
    val lineIndex = lineNumber - 1
    require(lineIndex in sourceLines.indices) { "Rule line $lineNumber is outside of the config" }
    sourceLines[lineIndex] = replacement.asSingleProfileLine().trim()
    return sourceLines.joinToString("\n").trimEnd() + "\n"
}

/** Removes exactly one parsed rule line and leaves all comments and other sections in place. */
fun String.withoutShadowrocketRuleLine(lineNumber: Int): String {
    val sourceLines = lines().toMutableList()
    val lineIndex = lineNumber - 1
    require(lineIndex in sourceLines.indices) { "Rule line $lineNumber is outside of the config" }
    sourceLines.removeAt(lineIndex)
    return sourceLines.joinToString("\n").trimEnd() + "\n"
}

/** Adds a rule immediately before FINAL, or at the end of [Rule] when FINAL has not been set yet. */
fun String.withShadowrocketRuleAdded(rawRule: String): String {
    val sourceLines = lines().toMutableList()
    val analysis = analyzeShadowrocketConfig()
    val finalRule = analysis.rules.firstOrNull(ShadowrocketRule::isFinal)
    if (finalRule != null) {
        sourceLines.add(finalRule.lineNumber - 1, rawRule.asSingleProfileLine().trim())
        return sourceLines.joinToString("\n").trimEnd() + "\n"
    }

    val ruleHeaderIndex = sourceLines.indexOfFirst { line ->
        line.shadowrocketSectionHeaderNameOrNull().equals("Rule", ignoreCase = true)
    }
    if (ruleHeaderIndex >= 0) {
        val insertionIndex = sourceLines
            .drop(ruleHeaderIndex + 1)
            .indexOfFirst { line ->
                val trimmed = line.trim()
                trimmed.startsWith("[") && trimmed.endsWith("]")
            }
            .let { nextSectionOffset ->
                if (nextSectionOffset < 0) sourceLines.size else ruleHeaderIndex + 1 + nextSectionOffset
            }
        sourceLines.add(insertionIndex, rawRule.asSingleProfileLine().trim())
    } else {
        if (sourceLines.isNotEmpty() && sourceLines.last().isNotBlank()) sourceLines += ""
        sourceLines += "[Rule]"
        sourceLines += rawRule.asSingleProfileLine().trim()
    }
    return sourceLines.joinToString("\n").trimEnd() + "\n"
}

/** Replaces or removes a [Proxy Group] line without touching comments or other sections. */
fun String.withShadowrocketProxyGroupLine(lineNumber: Int, replacement: String): String {
    return withShadowrocketRuleLine(lineNumber, replacement)
}

fun String.withoutShadowrocketProxyGroupLine(lineNumber: Int): String {
    return withoutShadowrocketRuleLine(lineNumber)
}

/** Adds a profile group at the end of [Proxy Group], creating that section if required. */
fun String.withShadowrocketProxyGroupAdded(rawGroup: String): String {
    val sourceLines = lines().toMutableList()
    val headerIndex = sourceLines.indexOfFirst { line ->
        line.shadowrocketSectionHeaderNameOrNull().equals("Proxy Group", ignoreCase = true)
    }
    if (headerIndex >= 0) {
        val nextSectionIndex = sourceLines
            .drop(headerIndex + 1)
            .indexOfFirst { line ->
                val trimmed = line.trim()
                trimmed.startsWith("[") && trimmed.endsWith("]")
            }
            .let { offset -> if (offset < 0) sourceLines.size else headerIndex + 1 + offset }
        sourceLines.add(nextSectionIndex, rawGroup.asSingleProfileLine().trim())
    } else {
        if (sourceLines.isNotEmpty() && sourceLines.last().isNotBlank()) sourceLines += ""
        sourceLines += "[Proxy Group]"
        sourceLines += rawGroup.asSingleProfileLine().trim()
    }
    return sourceLines.joinToString("\n").trimEnd() + "\n"
}

/** Reorders normal rules in the [Rule] section. */
fun String.withShadowrocketRulesReordered(
    fromRuleIndex: Int,
    toRuleIndex: Int,
): String {
    val analysis = analyzeShadowrocketConfig()
    val normalRules = analysis.rules.filterNot(ShadowrocketRule::isFinal)
    if (fromRuleIndex !in normalRules.indices || toRuleIndex !in normalRules.indices || fromRuleIndex == toRuleIndex) {
        return this
    }
    val reordered = normalRules.toMutableList()
    val moved = reordered.removeAt(fromRuleIndex)
    reordered.add(toRuleIndex, moved)

    val sourceLines = lines().toMutableList()
    val lineIndices = normalRules.map { it.lineNumber - 1 }
    reordered.forEachIndexed { i, rule ->
        sourceLines[lineIndices[i]] = rule.raw
    }
    return sourceLines.joinToString("\n").trimEnd() + "\n"
}

fun ShadowrocketRule.toShadowrocketLine(
    type: String = this.type,
    value: String = this.value,
    policy: String = this.policy,
): String {
    val options = this.option.orEmpty().split(',').map(String::trim).filter(String::isNotEmpty)
    val kept = options.filterNot { it.equals(DisabledRuleOption, ignoreCase = true) }
    val disabled = kept.size != options.size
    val option = if (disabled) kept.joinToString(", ").takeIf(String::isNotBlank) else this.option
    val body = if (type.equals("FINAL", ignoreCase = true)) {
        listOfNotNull("FINAL", policy.trim(), option?.takeIf(String::isNotBlank)).joinToString(",")
    } else {
        listOfNotNull(type.trim().uppercase(), value.trim(), policy.trim(), option?.takeIf(String::isNotBlank))
            .joinToString(",")
    }
    val line = if (remarks.isBlank()) body else "$body$RuleRemarksSeparator${remarks.trim()}"
    return (if (disabled) "# $DisabledRuleOption: $line" else line).asSingleProfileLine()
}

/** Rewrites rules still switched off by the old option as marked comments; every other line is left as it is. */
internal fun String.withDisabledRulesAsComments(): String {
    val old = analyzeShadowrocketConfig().rules.filter { rule ->
        rule.isDisabled && !rule.raw.trimStart().let { it.startsWith('#') || it.startsWith(';') }
    }
    if (old.isEmpty()) return this
    val sourceLines = lines().toMutableList()
    old.forEach { rule -> sourceLines[rule.lineNumber - 1] = rule.toShadowrocketLine() }
    return sourceLines.joinToString("\n")
}

/** Separator before the name of a rule; the leading space keeps `https://` inside values out of it. */
const val RuleRemarksSeparator = " // "

/** The text as one profile line: a line break in a value would start another entry or section. */
internal fun String.asSingleProfileLine(): String = replace(ProfileLineBreaks, " ")

private val ProfileLineBreaks = Regex("[\r\n]+")

/**
 * Whether [this] can be written as a rule value. Commas and parentheses would split or close a rule line, a line
 * break would add lines, and " //" would start the name of the rule.
 */
internal fun String.isSafeShadowrocketRuleValue(): Boolean =
    none { it == ',' || it == '(' || it == ')' || it == '\r' || it == '\n' } && " //" !in this

fun defaultShadowrocketConfig(): String = """
    # SKIPI configuration
    [General]
    dns-server = 94.140.14.14,94.140.15.15
    ipv6 = true

    [Rule]
    FINAL,PROXY
""".trimIndent() + "\n"

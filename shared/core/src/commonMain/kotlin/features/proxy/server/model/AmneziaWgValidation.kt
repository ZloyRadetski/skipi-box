// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

// ── AmneziaWG ────────────────────────────────────────────────────────────────

private const val AwgJcMin = 0
private const val AwgJcMax = 128
private const val AwgJSizeMin = 0
private const val AwgJSizeMax = 1280
private const val AwgSSizeMin = 0
private const val AwgSSizeMax = 1280
private const val AwgHeaderMin = 0L
private const val AwgHeaderMax = 4294967295L // 2^32 - 1 (uint32)

internal fun MutableList<ProxyServerValidationIssue>.validateAmneziaWgObfuscation(
    jc: String,
    jmin: String,
    jmax: String,
    s1: String,
    s2: String,
    s3: String,
    s4: String,
    h1: String,
    h2: String,
    h3: String,
    h4: String,
) {
    // jc
    if (jc.isNotBlank()) {
        val jcVal = jc.toIntOrNull()
        if (jcVal == null || jcVal !in AwgJcMin..AwgJcMax) {
            addIssue(ProxyServerValidationError.AmneziaWgJcOutOfRange, AwgJcMin, AwgJcMax)
        }
    }
    // jmin / jmax
    val jminVal = jmin.toIntOrNull()
    val jmaxVal = jmax.toIntOrNull()
    if (jmin.isNotBlank() && (jminVal == null || jminVal !in AwgJSizeMin..AwgJSizeMax)) {
        addIssue(ProxyServerValidationError.AmneziaWgJSizeOutOfRange, "Jmin", AwgJSizeMin, AwgJSizeMax)
    }
    if (jmax.isNotBlank() && (jmaxVal == null || jmaxVal !in AwgJSizeMin..AwgJSizeMax)) {
        addIssue(ProxyServerValidationError.AmneziaWgJSizeOutOfRange, "Jmax", AwgJSizeMin, AwgJSizeMax)
    }
    if (jminVal != null && jmaxVal != null && jminVal > jmaxVal) {
        addIssue(ProxyServerValidationError.AmneziaWgJminMaxInvalid)
    }
    // s1 / s4
    if (s1.isNotBlank() && (s1.toIntOrNull() == null || s1.toInt() !in AwgSSizeMin..AwgSSizeMax)) {
        addIssue(ProxyServerValidationError.AmneziaWgSSizeOutOfRange, "S1", AwgSSizeMin, AwgSSizeMax)
    }
    if (s2.isNotBlank() && (s2.toIntOrNull() == null || s2.toInt() !in AwgSSizeMin..AwgSSizeMax)) {
        addIssue(ProxyServerValidationError.AmneziaWgSSizeOutOfRange, "S2", AwgSSizeMin, AwgSSizeMax)
    }
    if (s3.isNotBlank() && (s3.toIntOrNull() == null || s3.toInt() !in AwgSSizeMin..AwgSSizeMax)) {
        addIssue(ProxyServerValidationError.AmneziaWgSSizeOutOfRange, "S3", AwgSSizeMin, AwgSSizeMax)
    }
    if (s4.isNotBlank() && (s4.toIntOrNull() == null || s4.toInt() !in AwgSSizeMin..AwgSSizeMax)) {
        addIssue(ProxyServerValidationError.AmneziaWgSSizeOutOfRange, "S4", AwgSSizeMin, AwgSSizeMax)
    }
    // h1..h4 are uint32 values or inclusive uint32 ranges. The native
    // AmneziaWG parser accepts the range form, for example 7291435-486117520.
    listOf("H1" to h1, "H2" to h2, "H3" to h3, "H4" to h4).forEach { (name, value) ->
        if (value.isNotBlank() && !value.isValidAmneziaWgHeaderRange()) {
            addIssue(ProxyServerValidationError.AmneziaWgHeaderInvalid, name, AwgHeaderMax)
        }
    }
}

/**
 * The native runner rejects a malformed I1..I5 obfuscation chain when it connects. Reporting it here
 * keeps the editor and the import honest; the rules are the runner's own.
 */
internal fun MutableList<ProxyServerValidationIssue>.validateAmneziaWgChains(chains: List<Pair<String, String>>) {
    chains.forEach { (name, chain) ->
        if (!chain.isValidAmneziaWgChain()) addIssue(ProxyServerValidationError.AmneziaWgChainInvalid, name)
    }
}

private const val AwgRangeMax = 65535

/** AmneziaWG 3.1 flags: empty or one of `on`/`off`/`true`/`false`/`1`/`0` (any letter case). */
internal fun MutableList<ProxyServerValidationIssue>.validateAmneziaWgFlags(flags: List<Pair<String, String>>) {
    flags.forEach { (name, value) ->
        if (value.isNotBlank() && value.awgFlagOrNull() == null) addIssue(ProxyServerValidationError.AmneziaWgBooleanInvalid, name)
    }
}

/** AmneziaWG 3.0 timing / padding / keepalive values: empty, `N` or `N-M`, 0..65535, N <= M. */
internal fun MutableList<ProxyServerValidationIssue>.validateAmneziaWgRanges(ranges: List<Pair<String, String>>) {
    ranges.forEach { (name, value) ->
        if (!value.isValidAmneziaWgU16Range()) addIssue(ProxyServerValidationError.AmneziaWgRangeInvalid, name, AwgRangeMax)
    }
}

private fun String.isValidAmneziaWgU16Range(): Boolean {
    if (isEmpty()) return true
    val parts = split('-')
    if (parts.size > 2 || parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return false
    val bounds = parts.map { it.toIntOrNull() ?: return false }
    return bounds.all { it in 0..AwgRangeMax } && bounds.first() <= bounds.last()
}

private const val AwgChainMaxBytes = 4096
private val AwgChainWhitespace = Regex("\\s+")

private fun String.isValidAmneziaWgChain(): Boolean {
    val spec = trim()
    if (spec.isEmpty()) return true
    if (spec.length > AwgChainMaxBytes) return false
    var remaining = spec
    var fixedBytes = 0
    while (remaining.isNotEmpty()) {
        if (!remaining.startsWith("<")) return false
        val end = remaining.indexOf('>')
        if (end < 0) return false
        val parts = remaining.substring(1, end).trim().split(AwgChainWhitespace).filter(String::isNotEmpty)
        if (parts.isEmpty() || parts.size > 2) return false
        val argument = parts.getOrNull(1).orEmpty()
        when (parts[0]) {
            "b" -> {
                val hex = argument.removePrefix("0x")
                val isHex = hex.all { char -> char in '0'..'9' || char in 'a'..'f' || char in 'A'..'F' }
                if (argument.isEmpty() || hex.isEmpty() || hex.length % 2 != 0 || !isHex) return false
                fixedBytes += hex.length / 2
            }
            "r", "rc", "rd", "dz" -> {
                if (argument.isEmpty() || !argument.all(Char::isDigit)) return false
                val length = argument.toIntOrNull() ?: return false
                if (length > AwgChainMaxBytes) return false
                fixedBytes += length
            }
            "t", "d", "ds" -> if (argument.isNotEmpty()) return false
            else -> return false
        }
        if (fixedBytes > AwgChainMaxBytes) return false
        remaining = remaining.substring(end + 1)
    }
    return true
}

private fun String.isValidAmneziaWgHeaderRange(): Boolean {
    if (this != trim()) return false
    val separator = indexOf('-')
    if (separator >= 0 && indexOf('-', startIndex = separator + 1) >= 0) return false
    val lowerText = if (separator >= 0) substring(0, separator) else this
    val upperText = if (separator >= 0) substring(separator + 1) else lowerText
    if (lowerText.isEmpty() || upperText.isEmpty() ||
        !lowerText.all(Char::isDigit) || !upperText.all(Char::isDigit)
    ) {
        return false
    }
    val lower = lowerText.toLongOrNull() ?: return false
    val upper = upperText.toLongOrNull() ?: return false
    return lower in AwgHeaderMin..AwgHeaderMax &&
        upper in AwgHeaderMin..AwgHeaderMax &&
        lower <= upper
}

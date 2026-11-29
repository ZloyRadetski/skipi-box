// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.list

/**
 * Whether a stored latency text reports a failed probe: a negative number, or one of the words probes put in
 * their failure texts. Blank text and the "being measured" marker are not failures; callers rank them themselves.
 */
fun isLatencyFailureText(text: String): Boolean {
    val value = text.trim()
    return value.startsWith("-") || LatencyFailureWords.any { word -> value.contains(word, ignoreCase = true) }
}

private val LatencyFailureWords = listOf("Failed", "Timeout", "Error")

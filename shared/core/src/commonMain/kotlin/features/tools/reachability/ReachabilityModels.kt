// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools.reachability

/** A country whose filtering the checker has lists for. [code] is its ISO 3166 code and the name of its list file. */
enum class CheckerCountry(val code: String) {
    Russia("ru"),
    Iran("ir"),
    China("cn"),
    ;

    companion object {
        /** The country of a direct address as a geo lookup names it; null for one without lists. */
        fun fromIsoCode(code: String?): CheckerCountry? = entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) }
    }
}

/**
 * The control groups of a country. Which of them open directly tells how the network filters: sites inside the
 * country stay open under a whitelist, neutral foreign ones close under it, and known blocked ones close under a
 * blacklist.
 */
enum class ControlGroup { Local, Foreign, Blocked }

/** A service whose availability the checker reports by name. */
data class CheckerService(
    val id: String,
    val name: String,
    val url: String,
    /** Text in the answer that means "not available in your region", compared ignoring case. */
    val unavailableMarkers: List<String> = emptyList(),
    /**
     * Where a server search asks for the service, when [url] cannot tell: a search only learns whether the answer
     * was 2xx, and some services answer an automated request with 403 even where they work.
     */
    val searchUrl: String? = null,
) {
    val searchAddress: String get() = searchUrl ?: url
}

/** Where a probe failed, as far as the platform can tell. */
enum class ProbeStage { Dns, Connect, Tls, Http, Cutoff, Timeout }

/** What one probe of one address saw. */
sealed interface ProbeResult {
    /** An HTTP answer; [body] is its first few kilobytes. */
    data class Answered(val status: Int, val body: String, val millis: Long) : ProbeResult

    /** The address was reached, but the probe could not read an answer: a TCP connect, or a delay-only measurement. */
    data class Connected(val millis: Long) : ProbeResult

    data class Failed(val stage: ProbeStage) : ProbeResult
}

enum class ServiceStatus { Available, RegionLocked, Unreachable }

/** How many sites of one control group answered. */
data class GroupScore(val reached: Int, val total: Int) {
    val isOpen: Boolean get() = total > 0 && reached * 2 >= total
}

/** What the direct path says about the network. */
enum class NetworkVerdict {
    /** Local, foreign and known blocked sites all open. */
    Open,

    /** Foreign sites open, known blocked ones do not. */
    Blacklist,

    /** Only sites inside the country open. */
    Whitelist,

    /** Nothing opens. */
    NoInternet,

    /** Foreign sites open while local ones do not: no known pattern. */
    Unclear,
}

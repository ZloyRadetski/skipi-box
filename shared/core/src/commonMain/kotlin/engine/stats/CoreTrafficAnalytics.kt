// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.stats

import engine.xray.XrayTags

data class XrayTrafficBytes(
    val uplink: Long = 0L,
    val downlink: Long = 0L,
) {
    operator fun plus(other: XrayTrafficBytes): XrayTrafficBytes = XrayTrafficBytes(
        uplink = uplink + other.uplink,
        downlink = downlink + other.downlink,
    )
}

data class XrayTrafficSessionSample(
    val speedBytesPerSecond: XrayTrafficBytes,
    val totalBytes: XrayTrafficBytes,
)

const val MinimumMeaningfulTrafficDeltaBytes = 2_048L

/** Aggregates Core inbound counters while omitting fixed Xray loopback inbounds. */
fun Map<String, XrayTrafficBytes>.aggregateInboundTraffic(
    excludedInboundTags: Set<String> = xrayTrafficExcludedInboundTags(),
): XrayTrafficBytes = asSequence()
    .filter { (tag, _) -> tag !in excludedInboundTags }
    .fold(XrayTrafficBytes()) { total, (_, bytes) -> total + bytes }

/** Returns the outbound that carried the most new traffic since the prior sample. */
fun Map<String, XrayTrafficBytes>.maxTrafficDeltaComparedTo(
    previous: Map<String, XrayTrafficBytes>,
    currentActiveTag: String? = null,
    minDeltaBytes: Long = MinimumMeaningfulTrafficDeltaBytes,
): String? {
    var maxTag: String? = null
    var maxDelta = 0L
    var currentDelta = 0L
    for ((tag, current) in this) {
        val before = previous[tag]
        val delta = (current.uplink - (before?.uplink ?: 0L)).coerceAtLeast(0L) +
            (current.downlink - (before?.downlink ?: 0L)).coerceAtLeast(0L)
        if (delta <= 0L) continue
        if (delta > maxDelta) {
            maxDelta = delta
            maxTag = tag
        }
        if (tag == currentActiveTag) currentDelta = delta
    }

    if (maxTag == null) return currentActiveTag

    if (currentActiveTag != null && currentDelta > 0L && maxDelta < currentDelta * 2) {
        return currentActiveTag
    }

    return if (maxDelta >= minDeltaBytes) {
        maxTag
    } else {
        currentActiveTag ?: maxTag
    }
}

class XrayTrafficSessionAccumulator {
    private var totalBytes = XrayTrafficBytes()
    private val speedSamples = ArrayDeque<XrayTrafficSpeedSample>()
    private var speedWindowElapsedMillis = 0L
    private var speedWindowUplink = 0L
    private var speedWindowDownlink = 0L

    fun record(
        delta: XrayTrafficBytes,
        elapsedMillis: Long,
    ): XrayTrafficSessionSample {
        val sampleElapsedMillis = elapsedMillis.coerceAtLeast(1L)
        totalBytes += delta
        speedSamples.addLast(
            XrayTrafficSpeedSample(
                bytes = delta,
                elapsedMillis = sampleElapsedMillis,
            ),
        )
        speedWindowElapsedMillis += sampleElapsedMillis
        speedWindowUplink += delta.uplink
        speedWindowDownlink += delta.downlink
        while (speedSamples.size > 1) {
            val oldest = speedSamples.first()
            if (speedWindowElapsedMillis - oldest.elapsedMillis < TrafficSpeedWindowMillis) break
            speedSamples.removeFirst()
            speedWindowElapsedMillis -= oldest.elapsedMillis
            speedWindowUplink -= oldest.bytes.uplink
            speedWindowDownlink -= oldest.bytes.downlink
        }

        val speedWindowSeconds = speedWindowElapsedMillis.toDouble() / 1000.0
        return XrayTrafficSessionSample(
            speedBytesPerSecond = XrayTrafficBytes(
                uplink = (speedWindowUplink / speedWindowSeconds).toLong(),
                downlink = (speedWindowDownlink / speedWindowSeconds).toLong(),
            ),
            totalBytes = totalBytes,
        )
    }
}

fun xrayTrafficExcludedInboundTags(): Set<String> = setOf(
    XrayTags.DEFAULT_ROUTE_LOOPBACK_INBOUND,
    XrayTags.DNS_PROXY_LOOPBACK_INBOUND,
)

private data class XrayTrafficSpeedSample(
    val bytes: XrayTrafficBytes,
    val elapsedMillis: Long,
)

private const val TrafficSpeedWindowMillis = 3_000L

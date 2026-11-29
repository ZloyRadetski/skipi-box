// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import engine.network.NetworkLimits
import engine.network.isIpv4Address
import engine.network.isIpv6Address
import engine.network.isPort
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import utils.toIntInRangeOrNull

private val DomainLabelRegex = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")
internal val HexRegex = Regex("[0-9a-fA-F]+")

private val HysteriaBandwidthRegex =
    Regex("0|[1-9][0-9]*(?:\\.[0-9]+)?(?:\\s*(?:[kKmMgGtT](?:[bB](?:[pP][sS])?)?|[bB](?:[pP][sS])?))?")

private const val WireguardMtuMin = 576
private const val WireguardMtuMax = 9000

internal fun MutableList<ProxyServerValidationIssue>.addIssue(
    error: ProxyServerValidationError,
    vararg values: Any?,
) {
    add(proxyValidationIssue(error, *values))
}

internal fun MutableList<ProxyServerValidationIssue>.validateRequired(
    value: String?,
    fieldName: String,
): Boolean {
    if (!value.isNullOrBlank()) return true
    addIssue(ProxyServerValidationError.RequiredField, fieldName)
    return false
}

internal fun MutableList<ProxyServerValidationIssue>.validateRemarks(remarks: String) {
    validateRequired(remarks, "remarks")
}

internal fun MutableList<ProxyServerValidationIssue>.validateServer(server: String) {
    val value = server.trim()
    if (!validateRequired(value, "server address")) return
    if (
        value.contains("://") ||
        value.any { it.isWhitespace() } ||
        value.any { it == '/' || it == '?' || it == '#' || it == '@' }
    ) {
        addIssue(ProxyServerValidationError.ServerAddressContainsInvalidContent)
        return
    }

    val host = if (value.startsWith("[") && value.endsWith("]")) {
        value.substring(1, value.length - 1)
    } else {
        value
    }
    if (!isIpv4Address(host) && !isIpv6Address(host) && !isValidDomain(host)) {
        addIssue(ProxyServerValidationError.InvalidServerAddress)
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validatePort(
    port: String,
    fieldName: String = "server port",
) {
    val value = port.trim()
    if (!validateRequired(value, fieldName)) return
    val number = value.toIntOrNull()
    if (number == null) {
        addIssue(ProxyServerValidationError.NumberRequired, fieldName)
        return
    }
    if (!number.isPort()) {
        addIssue(
            ProxyServerValidationError.PortOutOfRange,
            NetworkLimits.PORT_MIN,
            NetworkLimits.PORT_MAX,
        )
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateAllowed(
    value: String,
    fieldName: String,
    allowed: Set<String>,
    allowBlank: Boolean = false,
) {
    val normalized = value.trim()
    if (normalized.isBlank()) {
        if (!allowBlank) {
            addIssue(ProxyServerValidationError.RequiredField, fieldName)
        }
        return
    }
    if (normalized !in allowed) {
        addIssue(ProxyServerValidationError.UnsupportedValue, normalized)
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateCommonServerFields(
    remarks: String,
    server: String,
    port: String,
) {
    validateRemarks(remarks)
    validateServer(server)
    validatePort(port)
}

internal fun MutableList<ProxyServerValidationIssue>.validateOptionalUserPassword(
    user: String?,
    password: String?,
) {
    if (user.isNullOrBlank() && !password.isNullOrBlank()) {
        addIssue(ProxyServerValidationError.UsernameRequiredForPassword)
    }
    if (!user.isNullOrBlank() && password.isNullOrBlank()) {
        addIssue(ProxyServerValidationError.PasswordRequiredForUsername)
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateMtu(mtu: String) {
    if (mtu.isBlank()) return
    if (mtu.toIntOrNull() == null) {
        addIssue(ProxyServerValidationError.MtuNumberRequired)
        return
    }
    if (mtu.toIntInRangeOrNull(WireguardMtuMin..WireguardMtuMax) == null) {
        addIssue(ProxyServerValidationError.MtuOutOfRange, WireguardMtuMin, WireguardMtuMax)
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateHysteriaMultiPorts(mport: String) {
    if (mport.isBlank()) return
    mport.split(",").forEach { part ->
        val range = part.trim().split("-")
        if (range.size !in 1..2) {
            addIssue(ProxyServerValidationError.InvalidPortHoppingFormat)
            return@forEach
        }
        val before = size
        validatePort(range[0], "port hopping")
        if (before != size) return@forEach
        val start = range[0].trim().toInt()
        val end = if (range.size == 2) {
            val beforeEnd = size
            validatePort(range[1], "port hopping")
            if (beforeEnd != size) return@forEach
            range[1].trim().toInt()
        } else {
            start
        }
        if (start > end) {
            addIssue(ProxyServerValidationError.PortHoppingRangeInvalid)
        }
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateOptionalBandwidth(value: String, fieldName: String) {
    if (value.isBlank()) return
    if (!HysteriaBandwidthRegex.matches(value.trim())) {
        addIssue(ProxyServerValidationError.InvalidBandwidthFormat, fieldName)
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateOptionalSha256(value: String?, fieldName: String) {
    val hash = value.orEmpty()
    if (hash.isBlank()) return
    hash.split(",").forEach { item ->
        val normalized = item.trim().replace(":", "")
        if (normalized.length != 64 || !HexRegex.matches(normalized)) {
            addIssue(ProxyServerValidationError.Sha256Invalid, fieldName)
        }
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateOptionalJsonObject(value: String?, fieldName: String) {
    val text = value?.trim().orEmpty()
    if (text.isBlank()) return
    val jsonObject = runCatching {
        Json.parseToJsonElement(text)
    }.getOrNull() as? JsonObject
    if (jsonObject == null) {
        addIssue(ProxyServerValidationError.JsonObjectRequired, fieldName)
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateOptionalFingerprint(value: String?, forReality: Boolean) {
    if (value.isNullOrBlank()) return
    if (!isKnownTlsFingerprint(value, forReality)) {
        addIssue(ProxyServerValidationError.UnsupportedValue, value.trim())
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateOptionalAlpn(value: String?) {
    if (value.isNullOrBlank()) return
    val allowed = setOf("h3", "h2", "http/1.1")
    value.split(",").forEach { item ->
        val normalized = item.trim()
        if (normalized !in allowed) {
            addIssue(ProxyServerValidationError.UnsupportedAlpn, normalized)
        }
    }
}

private fun isValidDomain(value: String): Boolean {
    if (value == "localhost") return true
    if (value.length > 253 || value.startsWith(".") || value.endsWith(".")) return false
    return value.split(".").all { label ->
        label.length in 1..63 && DomainLabelRegex.matches(label)
    }
}

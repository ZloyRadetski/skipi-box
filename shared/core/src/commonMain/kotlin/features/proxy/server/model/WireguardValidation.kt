// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import engine.network.NetworkLimits
import engine.network.isIpv4Address
import engine.network.isIpv6Address
import utils.toIntInRangeOrNull

private val WireguardKeyRegex = Regex("[A-Za-z0-9+/]{42}[AEIMQUYcgkosw048]=")

internal fun MutableList<ProxyServerValidationIssue>.validateWireguardKey(
    value: String,
    fieldName: String,
    required: Boolean = true,
) {
    if (value.isBlank()) {
        if (required) {
            addIssue(ProxyServerValidationError.RequiredField, fieldName)
        }
        return
    }
    if (!WireguardKeyRegex.matches(value.trim())) {
        addIssue(ProxyServerValidationError.WireguardKeyInvalid, fieldName)
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateWireguardReserved(reserved: String) {
    if (reserved.isBlank()) return
    val parts = reserved.split(",")
    if (parts.size != 3) {
        addIssue(ProxyServerValidationError.WireguardReservedCountInvalid)
        return
    }
    parts.forEach { part ->
        if (part.toIntInRangeOrNull(NetworkLimits.IPV4_OCTET_MIN..NetworkLimits.IPV4_OCTET_MAX) == null) {
            addIssue(
                ProxyServerValidationError.WireguardReservedValueInvalid,
                NetworkLimits.IPV4_OCTET_MIN,
                NetworkLimits.IPV4_OCTET_MAX,
            )
        }
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateWireguardAddresses(addresses: String) {
    if (addresses.isBlank()) return
    addresses.split(",").forEach { address ->
        val value = address.trim()
        val slashIndex = value.lastIndexOf('/')
        if (value.isBlank() || slashIndex <= 0 || slashIndex == value.lastIndex) {
            addIssue(ProxyServerValidationError.LocalAddressCidrRequired)
            return@forEach
        }
        val host = value.substring(0, slashIndex)
        val prefix = value.substring(slashIndex + 1).toIntOrNull()
        if (prefix == null) {
            addIssue(ProxyServerValidationError.LocalAddressPrefixNumberRequired)
            return@forEach
        }
        val validPrefix = when {
            isIpv4Address(host) -> prefix in 0..32
            isIpv6Address(host) -> prefix in 0..128
            else -> false
        }
        if (!validPrefix) {
            addIssue(ProxyServerValidationError.InvalidLocalAddressCidr)
        }
    }
}

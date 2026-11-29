// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.network

data class NetworkCidrAddress(
    val address: String,
    val prefixLength: Int,
)

private val Ipv6HextetRegex = Regex("[0-9A-Fa-f]{1,4}")

fun isCidrAddress(cidr: String): Boolean = parseCidrAddressOrNull(cidr) != null

fun parseCidrAddressOrNull(cidr: String): NetworkCidrAddress? {
    val parts = cidr.trim().split("/", limit = 2)
    if (parts.size != 2) return null

    val address = parts[0].trim()
    val prefixLength = parsePrefixLength(parts[1]) ?: return null
    val prefixRange = when {
        address.contains(":") -> NetworkLimits.IPV6_PREFIX_MIN..NetworkLimits.IPV6_PREFIX_MAX
        address.contains(".") -> NetworkLimits.IPV4_PREFIX_MIN..NetworkLimits.IPV4_PREFIX_MAX
        else -> return null
    }
    val validAddress = when {
        address.contains(":") -> isIpv6Address(address)
        address.contains(".") -> isIpv4Address(address)
        else -> false
    }
    if (!validAddress || prefixLength !in prefixRange) return null
    return NetworkCidrAddress(address = address, prefixLength = prefixLength)
}

fun isIpAddress(address: String): Boolean {
    val trimmed = address.trim()
    return isIpv4Address(trimmed) || isIpv6Address(trimmed)
}

fun isIpOrCidrAddress(value: String): Boolean {
    val trimmed = value.trim()
    return isIpAddress(trimmed) || isCidrAddress(trimmed)
}

/**
 * A domain that can name an entry of a DNS hosts table or a DNS server: labels of letters, digits and inner
 * hyphens, with at most one trailing dot.
 */
fun isDnsHostDomain(domain: String): Boolean {
    val normalized = domain.removeSuffix(".")
    if (normalized.isEmpty() || normalized.length > 253) return false
    if (normalized.any { it.isWhitespace() || it == '/' || it == ':' }) return false
    return normalized.split('.').all { label ->
        label.isNotEmpty() && label.length <= 63 && label.first() != '-' && label.last() != '-' &&
            label.all { it.isLetterOrDigit() || it == '-' }
    }
}

fun isPortList(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return true

    return trimmed.split(",").all { segment ->
        val bounds = segment.trim().split("-")
        when (bounds.size) {
            1 -> bounds[0].toPortOrNull() != null
            2 -> {
                val start = bounds[0].toPortOrNull()
                val end = bounds[1].toPortOrNull()
                start != null && end != null && start <= end
            }
            else -> false
        }
    }
}

fun Int.isPort(): Boolean = this in NetworkLimits.PORT_MIN..NetworkLimits.PORT_MAX

fun String.toPortOrNull(): Int? {
    val value = trim()
    if (value.isEmpty() || !value.all(Char::isDigit)) return null
    return value.toIntOrNull()?.takeIf { it in NetworkLimits.PORT_MIN..NetworkLimits.PORT_MAX }
}

fun isIpv4Address(address: String): Boolean {
    val octets = address.split(".")
    return octets.size == 4 && octets.all { octet ->
        octet.isNotEmpty() &&
            octet.all(Char::isDigit) &&
            octet.toIntOrNull()?.let { it in NetworkLimits.IPV4_OCTET_MIN..NetworkLimits.IPV4_OCTET_MAX } == true
    }
}

fun isIpv6Address(address: String): Boolean {
    if (address.isBlank()) return false
    val hextetsOnly = address.withTrailingIpv4AsHextets() ?: return false

    val compressedParts = hextetsOnly.split("::")
    if (compressedParts.size > 2) return false
    if (compressedParts.size == 1) return parseIpv6Hextets(hextetsOnly)?.size == 8

    val left = parseIpv6Hextets(compressedParts[0]) ?: return false
    val right = parseIpv6Hextets(compressedParts[1]) ?: return false
    return left.size + right.size < 8
}

/**
 * A dotted IPv4 address may end an IPv6 one (`::ffff:192.0.2.1`), where it stands for the last two hextets.
 * Returns null when the dotted ending is not an IPv4 address.
 */
private fun String.withTrailingIpv4AsHextets(): String? {
    val tailStart = lastIndexOf(':') + 1
    if (tailStart == 0 || '.' !in substring(tailStart)) return this
    return if (isIpv4Address(substring(tailStart))) substring(0, tailStart) + "0:0" else null
}

private fun parsePrefixLength(prefix: String): Int? {
    if (prefix.isEmpty() || !prefix.all(Char::isDigit)) return null
    return prefix.toIntOrNull()
}

private fun parseIpv6Hextets(section: String): List<String>? {
    if (section.isEmpty()) return emptyList()

    val hextets = section.split(":")
    if (hextets.any { it.isEmpty() || !Ipv6HextetRegex.matches(it) }) return null
    return hextets
}

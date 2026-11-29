// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import engine.network.NetworkLimits
import engine.network.isIpv4Address
import engine.network.isIpv6Address
import engine.network.isPort
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import utils.decodeUrlSafeBase64NoPaddingOrNull
import utils.decodeUrlSafeBase64OptionalPaddingOrNull
import utils.toCsvValues
import utils.toIntInRangeOrNull

private val DomainLabelRegex = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")
private val HexRegex = Regex("[0-9a-fA-F]+")
private val RawUrlSafeBase64Regex = Regex("[A-Za-z0-9_-]+")
private val UrlSafeBase64Regex = Regex("[A-Za-z0-9_-]+={0,2}")
private val UuidRegex = Regex(
    "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-5][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}",
)
private val WireguardKeyRegex = Regex("[A-Za-z0-9+/]{42}[AEIMQUYcgkosw048]=")
private val HysteriaBandwidthRegex =
    Regex("0|[1-9][0-9]*(?:\\.[0-9]+)?(?:\\s*(?:[kKmMgGtT](?:[bB](?:[pP][sS])?)?|[bB](?:[pP][sS])?))?")
private const val XrayUserIdMaxBytes = 30
private const val KcpMtuMin = 576
private const val KcpMtuMax = 1460
private const val KcpTtiMin = 10
private const val KcpTtiMax = 100
private const val WireguardMtuMin = 576
private const val WireguardMtuMax = 9000
private const val RealityPublicKeyBytes = 32
private const val RealityMldsa65VerifyBytes = 1952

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

internal fun MutableList<ProxyServerValidationIssue>.validateV2RayParameters(
    params: V2RayParameters,
    allowXdrive: Boolean = false,
) {
    val type = params.type.ifBlank { "raw" }
    val security = params.security.ifBlank { "none" }
    validateOptionalJsonObject(params.fm, "FinalMask")
    validateAllowed(
        type,
        "transport protocol",
        setOf("tcp", "raw", "kcp", "mkcp", "ws", "websocket", "httpupgrade", "xhttp", "splithttp", "grpc", "xdrive"),
    )
    validateAllowed(security, "transport security", setOf("none", "tls", "reality"))

    when (type) {
        "tcp", "raw" -> validateAllowed(params.headerType ?: "none", "header type", setOf("none", "http"))
        "kcp", "mkcp" -> {
            validateAllowed(
                params.headerType ?: "none",
                "mKCP header type",
                setOf("none", "srtp", "utp", "wechat-video", "dtls", "wireguard", "dns"),
            )
            validateOptionalIntRange(params.mtu, "mKCP MTU", KcpMtuMin, KcpMtuMax)
            validateOptionalIntRange(params.tti, "mKCP TTI", KcpTtiMin, KcpTtiMax)
        }

        "ws", "websocket", "httpupgrade", "xhttp", "splithttp" -> validateOptionalPath(params.path, "$type path")
        "grpc" -> validateAllowed(params.mode ?: "gun", "gRPC mode", setOf("gun", "multi"))
    }
    if (type in setOf("ws", "websocket", "httpupgrade")) {
        validateOptionalJsonObject(params.headers, "$type headers")
    }
    if (type in setOf("xhttp", "splithttp")) {
        validateAllowed(params.mode ?: "auto", "XHTTP mode", setOf("auto", "packet-up", "stream-up", "stream-one"))
        validateOptionalJsonObject(params.extra, "XHTTP Extra")
    }
    if (type == "xdrive") {
        // The core's validateXDrive: "the xdrive transport can only be used by VLESS".
        if (allowXdrive) validateXdrive(params) else addIssue(ProxyServerValidationError.UnsupportedValue, "XDRIVE requires VLESS")
    }

    when (security) {
        "none" -> Unit
        "tls" -> {
            validateOptionalFingerprint(params.fp, forReality = false)
            validateOptionalAlpn(params.alpn)
            validateOptionalSha256(params.pcs, "certificate fingerprint")
        }

        "reality" -> {
            if (type !in setOf("tcp", "raw", "xhttp", "splithttp", "grpc")) {
                addIssue(ProxyServerValidationError.RealityTransportUnsupported)
            }
            validateRealityPublicKey(params.pbk.orEmpty())
            validateRequired(params.fp, "TLS fingerprint")
            validateOptionalFingerprint(params.fp, forReality = true)
            validateOptionalRealityMldsa65Verify(params.pqv)
            validateOptionalPath(params.spx, "SpiderX")
            val shortId = params.sid.orEmpty()
            if (shortId.isNotBlank() && (shortId.length > 16 || shortId.length % 2 != 0 || !HexRegex.matches(shortId))) {
                addIssue(ProxyServerValidationError.RealityShortIdInvalid)
            }
        }
    }
}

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

/** RFC 9110 token characters: what the core's httpguts.ValidHeaderFieldName accepts. */
private val HeaderNameRegex = Regex("^[!#$%&'*+\\-.^_`|~0-9A-Za-z]+$")

/**
 * Extra request headers: a JSON object of strings. [reservedNames] (lower case) are set by the core itself, and
 * [credentialsHeader] is refused because the user and password already fill it.
 */
internal fun MutableList<ProxyServerValidationIssue>.validateHttpHeaderJsonObject(
    headers: String,
    fieldName: String,
    reservedNames: Set<String>,
    credentialsHeader: String?,
) {
    if (headers.isBlank()) return
    val parsed = runCatching { Json.parseToJsonElement(headers.trim()) }.getOrNull() as? JsonObject
    if (parsed == null) {
        addIssue(ProxyServerValidationError.JsonObjectRequired, fieldName)
        return
    }
    parsed.forEach { (name, element) ->
        val value = (element as? JsonPrimitive)?.takeIf { it.isString }?.content
        // httpguts.ValidHeaderFieldValue: no control characters except tab, and no DEL
        val valueOk = value != null && value.all { it == '\t' || (it.code >= 0x20 && it.code != 0x7f) }
        when {
            !HeaderNameRegex.matches(name) || !valueOk -> addIssue(ProxyServerValidationError.UnsupportedValue, name)
            name.lowercase() in reservedNames -> addIssue(ProxyServerValidationError.UnsupportedValue, name)
            name.equals(credentialsHeader, ignoreCase = true) ->
                addIssue(ProxyServerValidationError.UnsupportedValue, name)
        }
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateRealityPublicKey(value: String) {
    val key = value.trim()
    if (!validateRequired(key, "Reality PublicKey")) return
    val decoded = if (UrlSafeBase64Regex.matches(key)) {
        key.decodeUrlSafeBase64OptionalPaddingOrNull()
    } else {
        null
    }
    if (decoded?.size != RealityPublicKeyBytes) {
        addIssue(ProxyServerValidationError.RealityPublicKeyInvalid)
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateOptionalXrayUserId(value: String) {
    val normalized = value.trim()
    if (normalized.isBlank()) return
    if (UuidRegex.matches(normalized)) return
    if (normalized.encodeToByteArray().size >= XrayUserIdMaxBytes) {
        addIssue(ProxyServerValidationError.XrayUserIdInvalid, XrayUserIdMaxBytes)
    }
}

internal fun MutableList<ProxyServerValidationIssue>.validateVlessEncryption(value: String) {
    val encryption = value.ifBlank { "none" }
    if (encryption == "none") return

    val blocks = encryption.split(".")
    if (blocks.size < 4) {
        addIssue(ProxyServerValidationError.InvalidVlessEncryption)
        return
    }
    validateAllowed(blocks[0], "VLESS handshake", setOf("mlkem768x25519plus"))
    validateAllowed(blocks[1], "VLESS encryption method", setOf("native", "xorpub", "random"))
    validateAllowed(blocks[2], "VLESS session mode", setOf("0rtt", "1rtt"))

    val paddingBlocks = blocks.drop(3).dropLast(1)
    if (paddingBlocks.isNotEmpty()) {
        if (paddingBlocks.size % 2 == 0) {
            addIssue(ProxyServerValidationError.VlessPaddingBoundaryInvalid)
        }
        paddingBlocks.forEachIndexed { index, block ->
            validateVlessPaddingBlock(block, if (index % 2 == 0) "padding" else "delay", firstPadding = index == 0)
        }
    }
    validateVlessEncryptionVerifier(blocks.last())
}

internal fun MutableList<ProxyServerValidationIssue>.validateOptionalPositivePortInterval(value: String) {
    if (value.isBlank()) return
    val seconds = value.toIntOrNull()
    if (seconds == null) {
        addIssue(ProxyServerValidationError.PortHoppingIntervalNumberRequired)
        return
    }
    if (seconds < 5) {
        addIssue(ProxyServerValidationError.PortHoppingIntervalTooSmall)
    }
}

private fun MutableList<ProxyServerValidationIssue>.validateVlessEncryptionVerifier(value: String) {
    val verifier = value.trim()
    if (!validateRequired(verifier, "VLESS encryption verifier")) return
    if (decodeRawUrlSafeBase64(verifier) == null) {
        addIssue(ProxyServerValidationError.VlessEncryptionVerifierInvalid)
    }
}

private fun MutableList<ProxyServerValidationIssue>.validateVlessPaddingBlock(
    block: String,
    fieldName: String,
    firstPadding: Boolean,
) {
    val parts = block.split("-")
    if (parts.size != 3) {
        addIssue(ProxyServerValidationError.VlessPaddingFormatInvalid)
        return
    }
    val probability = parts[0].toIntInRangeOrNull(0..100)
    val min = parts[1].toIntInRangeOrNull(0..Int.MAX_VALUE)
    val max = parts[2].toIntOrNull()
    if (probability == null || min == null || max == null || max < min) {
        addIssue(ProxyServerValidationError.VlessPaddingRangeInvalid)
        return
    }
    if (firstPadding && (probability != 100 || min <= 0)) {
        addIssue(ProxyServerValidationError.VlessFirstPaddingInvalid)
    }
}

private val XdriveServices = setOf("google-drive", "template", "s3", "local")
private const val XdriveGoogleDriveSecretCount = 3

/** Mirrors the checks the Xray core makes when it builds `xdriveSettings`. */
private fun MutableList<ProxyServerValidationIssue>.validateXdrive(params: V2RayParameters) {
    validateOptionalJsonObject(params.extra, "XDRIVE Extra")
    val extra = runCatching { Json.parseToJsonElement(params.extra.orEmpty().ifBlank { "{}" }) }
        .getOrNull() as? JsonObject ?: JsonObject(emptyMap())
    val service = params.xdService.orEmpty().trim()
    validateAllowed(service, "XDRIVE service", XdriveServices)
    when (service) {
        "google-drive" -> {
            if (params.xdSecrets.toCsvValues().size != XdriveGoogleDriveSecretCount) {
                addIssue(
                    ProxyServerValidationError.ValueOutOfRange,
                    XdriveGoogleDriveSecretCount,
                    XdriveGoogleDriveSecretCount,
                )
            }
        }
        "template" -> if (extra["template"] !is JsonObject) {
            addIssue(ProxyServerValidationError.RequiredField, "template")
        }
        "s3" -> validateXdriveS3(params, extra)
    }
    validateXmuxRanges(extra["xmux"] as? JsonObject)
}

/** The core refuses `maxConnections` together with `maxConcurrency` (XDRIVE and MASQUE alike). */
internal fun MutableList<ProxyServerValidationIssue>.validateXmuxRanges(xmux: JsonObject?) {
    if (xmux != null && xmux["maxConnections"].isNonZeroXmuxRange() && xmux["maxConcurrency"].isNonZeroXmuxRange()) {
        addIssue(ProxyServerValidationError.UnsupportedValue, "xmux maxConnections + maxConcurrency")
    }
}

/** The checks of the core's ValidateS3Config that do not need the network; region and addressing stay with the core. */
private fun MutableList<ProxyServerValidationIssue>.validateXdriveS3(params: V2RayParameters, extra: JsonObject) {
    val s3 = extra["s3"] as? JsonObject
    if (s3 == null) {
        addIssue(ProxyServerValidationError.RequiredField, "s3")
        return
    }
    val endpoint = (s3["endpoint"] as? JsonPrimitive)?.content.orEmpty().trim()
    if (endpoint.isBlank()) {
        addIssue(ProxyServerValidationError.RequiredField, "S3 endpoint")
    } else {
        val rest = endpoint.substringAfter("://", missingDelimiterValue = "")
        val authority = rest.substringBefore('/')
        val hasScheme = endpoint.startsWith("http://", ignoreCase = true) || endpoint.startsWith("https://", ignoreCase = true)
        if (!hasScheme || authority.isBlank() || '@' in authority || '?' in endpoint || '#' in endpoint) {
            addIssue(ProxyServerValidationError.UnsupportedValue, endpoint)
        }
    }
    val bucket = (s3["bucket"] as? JsonPrimitive)?.content.orEmpty()
    if (bucket.isBlank()) {
        addIssue(ProxyServerValidationError.RequiredField, "S3 bucket")
    } else if ('/' in bucket) {
        addIssue(ProxyServerValidationError.UnsupportedValue, bucket)
    }

    val folder = params.xdFolder.orEmpty().trim().removeSuffix("/")
    if (folder.isBlank()) {
        addIssue(ProxyServerValidationError.RequiredField, "remote folder")
    } else if (folder.split('/').any { it.isEmpty() || it == "." || it == ".." }) {
        addIssue(ProxyServerValidationError.UnsupportedValue, folder)
    }

    val secrets = params.xdSecrets.toCsvValues()
    if (secrets.size !in 2..3) {
        addIssue(ProxyServerValidationError.ValueOutOfRange, 2, 3)
    } else if (secrets.first().any { it == '/' || it.isWhitespace() }) {
        addIssue(ProxyServerValidationError.UnsupportedValue, "AccessKeyID")
    }
}

/** XMUX ranges are a number or a "from-to" string; absent, 0 and "0-0" mean "not set". */
private fun JsonElement?.isNonZeroXmuxRange(): Boolean {
    val text = (this as? JsonPrimitive)?.content?.trim().orEmpty()
    if (text.isEmpty()) return false
    return text.split('-').any { part -> part.trim().toIntOrNull()?.let { it != 0 } ?: true }
}

private fun MutableList<ProxyServerValidationIssue>.validateOptionalIntRange(
    value: String?,
    fieldName: String,
    min: Int,
    max: Int,
) {
    if (value.isNullOrBlank()) return
    if (value.toIntOrNull() == null) {
        addIssue(ProxyServerValidationError.NumberRequired, fieldName)
        return
    }
    if (value.toIntInRangeOrNull(min..max) == null) {
        addIssue(ProxyServerValidationError.ValueOutOfRange, min, max)
    }
}

private fun MutableList<ProxyServerValidationIssue>.validateOptionalPath(value: String?, fieldName: String) {
    val path = value.orEmpty()
    if (path.isNotBlank() && !path.startsWith("/")) {
        addIssue(ProxyServerValidationError.PathMustStartWithSlash)
    }
}

private fun MutableList<ProxyServerValidationIssue>.validateOptionalRealityMldsa65Verify(value: String?) {
    val verify = value?.trim().orEmpty()
    if (verify.isBlank()) return
    val decoded = decodeRawUrlSafeBase64(verify)
    if (decoded?.size != RealityMldsa65VerifyBytes) {
        addIssue(ProxyServerValidationError.RealityMldsa65VerifyInvalid)
    }
}

private fun decodeRawUrlSafeBase64(value: String): ByteArray? {
    if (!RawUrlSafeBase64Regex.matches(value)) return null
    return value.decodeUrlSafeBase64NoPaddingOrNull()
}

private fun MutableList<ProxyServerValidationIssue>.validateOptionalFingerprint(value: String?, forReality: Boolean) {
    if (value.isNullOrBlank()) return
    if (!isKnownTlsFingerprint(value, forReality)) {
        addIssue(ProxyServerValidationError.UnsupportedValue, value.trim())
    }
}

private fun MutableList<ProxyServerValidationIssue>.validateOptionalAlpn(value: String?) {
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


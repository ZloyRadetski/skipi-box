// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import utils.decodeUrlSafeBase64NoPaddingOrNull
import utils.decodeUrlSafeBase64OptionalPaddingOrNull
import utils.toCsvValues
import utils.toIntInRangeOrNull

private val RawUrlSafeBase64Regex = Regex("[A-Za-z0-9_-]+")
private val UrlSafeBase64Regex = Regex("[A-Za-z0-9_-]+={0,2}")
private val UuidRegex = Regex(
    "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-5][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}",
)

private const val XrayUserIdMaxBytes = 30
private const val KcpMtuMin = 576
private const val KcpMtuMax = 1460
private const val KcpTtiMin = 10
private const val KcpTtiMax = 100

private const val RealityPublicKeyBytes = 32
private const val RealityMldsa65VerifyBytes = 1952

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

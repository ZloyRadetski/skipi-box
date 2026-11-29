// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import java.nio.charset.StandardCharsets
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The hardware ID sent to subscription servers: 64 lowercase hex digits of an HMAC over what identifies this
 * installation. Servers bind a subscription to it, so the salt, the separator and the order of [identityParts]
 * on each platform must stay as they are.
 */
fun subscriptionHwid(identityParts: List<String>): String {
    val mac = Mac.getInstance(MacAlgorithm).apply {
        init(SecretKeySpec(Salt.toByteArray(StandardCharsets.UTF_8), MacAlgorithm))
    }
    return mac.doFinal(identityParts.joinToString(PartSeparator).toByteArray(StandardCharsets.UTF_8))
        .joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and 0xff) }
}

private const val MacAlgorithm = "HmacSHA256"
private const val Salt = "SKIPI::subscription-hwid::v1::Radetski"
private const val PartSeparator = ":"

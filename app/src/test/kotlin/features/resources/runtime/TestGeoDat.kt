// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.runtime

import java.io.ByteArrayOutputStream

/** A minimal geo file (GeoSiteList/GeoIPList) with one small entry per code, for tests that need a real one. */
internal fun testGeoDat(vararg codes: String): ByteArray = ByteArrayOutputStream().apply {
    codes.forEach { code ->
        val name = code.encodeToByteArray()
        val payload = byteArrayOf(0x0A, name.size.toByte()) + name + byteArrayOf(0x12, 1, 0x61)
        write(0x0A)
        write(payload.size)
        write(payload)
    }
}.toByteArray()

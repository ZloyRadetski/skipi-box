// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.proxy.server.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CountryFlagCodeTest {
    // Regional-indicator pairs written as escapes so the test does not depend on the source encoding.
    private val netherlands = "🇳🇱"
    private val finland = "🇫🇮"
    private val europeanUnion = "🇪🇺"

    @Test
    fun flagEmojiMapsToLowercaseIsoCode() {
        assertEquals("nl", countryCodeOfFlag(netherlands))
        assertEquals("fi", countryCodeOfFlag(finland))
        assertEquals("eu", countryCodeOfFlag(europeanUnion))
    }

    @Test
    fun surroundingTextOrNonFlagsGiveNoCode() {
        assertEquals("nl", countryCodeOfFlag(" $netherlands Amsterdam"))
        assertNull(countryCodeOfFlag(null))
        assertNull(countryCodeOfFlag(""))
        assertNull(countryCodeOfFlag("Amsterdam"))
        assertNull(countryCodeOfFlag("🌐")) // globe emoji
    }
}

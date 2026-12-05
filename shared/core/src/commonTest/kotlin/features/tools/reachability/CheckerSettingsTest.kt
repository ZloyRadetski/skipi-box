// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools.reachability

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CheckerSettingsTest {
    @Test
    fun anOwnAddressIsAddedOnceInItsNormalForm() {
        val once = CheckerSettings().withCustom("  Example.com ")!!
        assertEquals(listOf("https://example.com/"), once.custom)
        assertEquals(once, once.withCustom("https://example.com/"))
    }

    @Test
    fun anAddressThatCannotBeCheckedIsNotAdded() {
        assertNull(CheckerSettings().withCustom("not a host"))
    }

    @Test
    fun anOwnAddressIsRemoved() {
        val settings = CheckerSettings(custom = listOf("https://example.com/", "1.2.3.4:443"))
        assertEquals(listOf("1.2.3.4:443"), settings.withoutCustom("https://example.com/").custom)
    }

    @Test
    fun aBuiltInEntryIsSwitchedOffAndBackOn() {
        val off = CheckerSettings().withEnabled("chatgpt", enabled = false)
        assertTrue("chatgpt" in off.disabled)
        assertEquals(CheckerSettings(), off.withEnabled("chatgpt", enabled = true))
    }

    @Test
    fun resetKeepsTheCountryAndForgetsTheRest() {
        val settings = CheckerSettings(
            country = CheckerCountry.Iran,
            disabled = setOf("chatgpt"),
            custom = listOf("https://example.com/"),
        )
        assertEquals(CheckerSettings(country = CheckerCountry.Iran), settings.reset())
    }

    @Test
    fun settingsSurviveTheirTextForm() {
        val settings = CheckerSettings(
            country = CheckerCountry.China,
            disabled = setOf("netflix"),
            custom = listOf("https://example.com/", "1.2.3.4:443"),
            searchServices = setOf("gemini"),
        )
        assertEquals(settings, CheckerSettings.decode(settings.encode()))
        assertEquals(CheckerSettings(), CheckerSettings.decode(""))
        assertEquals(CheckerSettings(), CheckerSettings.decode("{broken"))
    }
}

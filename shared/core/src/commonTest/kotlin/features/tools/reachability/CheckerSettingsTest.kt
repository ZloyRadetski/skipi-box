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
    fun aSiteIsPinnedOnceInTheOrderOfPinningAndUnpinned() {
        val pinned = CheckerSettings().withPinned("ya.ru", true).withPinned("https://example.com/", true).withPinned("ya.ru", true)
        assertEquals(listOf("ya.ru", "https://example.com/"), pinned.pinned)
        assertTrue(pinned.isPinned("ya.ru"))
        assertEquals(listOf("https://example.com/"), pinned.withPinned("ya.ru", false).pinned)
    }

    @Test
    fun aRemovedOwnAddressIsNoLongerPinned() {
        val settings = CheckerSettings(custom = listOf("https://example.com/"), pinned = listOf("https://example.com/", "ya.ru"))
        assertEquals(listOf("ya.ru"), settings.withoutCustom("https://example.com/").pinned)
    }

    @Test
    fun resetUnpinsEverySite() {
        assertEquals(CheckerSettings(), CheckerSettings(pinned = listOf("ya.ru")).reset())
    }

    @Test
    fun settingsWrittenBeforePinsHaveNone() {
        assertEquals(emptyList(), CheckerSettings.decode("""{"disabled": ["netflix"]}""").pinned)
    }

    @Test
    fun settingsSurviveTheirTextForm() {
        val settings = CheckerSettings(
            country = CheckerCountry.China,
            disabled = setOf("netflix"),
            custom = listOf("https://example.com/", "1.2.3.4:443"),
            searchServices = setOf("gemini"),
            pinned = listOf("ya.ru"),
        )
        assertEquals(settings, CheckerSettings.decode(settings.encode()))
        assertEquals(CheckerSettings(), CheckerSettings.decode(""))
        assertEquals(CheckerSettings(), CheckerSettings.decode("{broken"))
    }
}

class CheckerCountrySitesTest {
    private val russia = CountryList(
        version = 1,
        country = CheckerCountry.Russia,
        local = listOf("ya.ru", "sberbank.ru"),
        foreign = listOf("example.com"),
        blocked = listOf("x.com"),
    )
    private val iran = russia.copy(country = CheckerCountry.Iran)

    @Test
    fun aBuiltInSiteIsRemovedOnlyFromItsCountry() {
        val settings = CheckerSettings().withoutSite(CheckerCountry.Russia, "sberbank.ru")
        assertEquals(listOf("ya.ru"), settings.edit(russia).local)
        assertEquals(listOf("ya.ru", "sberbank.ru"), settings.edit(iran).local)
    }

    @Test
    fun anOwnControlSiteJoinsItsGroupInItsNormalForm() {
        val settings = CheckerSettings().withSite(CheckerCountry.Russia, ControlGroup.Foreign, " Example.org ")!!
        val edited = settings.edit(russia)
        assertEquals(listOf("example.com", "https://example.org/"), edited.foreign)
        assertEquals(listOf("ya.ru", "sberbank.ru"), edited.local)
        assertEquals(settings, settings.withSite(CheckerCountry.Russia, ControlGroup.Foreign, "https://example.org/"))
    }

    @Test
    fun aRemovedBuiltInSiteAddedAgainComesBackOnce() {
        val settings = CheckerSettings()
            .withoutSite(CheckerCountry.Russia, "sberbank.ru")
            .withSite(CheckerCountry.Russia, ControlGroup.Local, "sberbank.ru")!!
        assertEquals(listOf("ya.ru", "sberbank.ru"), settings.edit(russia).local)
    }

    @Test
    fun anOwnControlSiteIsRemoved() {
        val settings = CheckerSettings()
            .withSite(CheckerCountry.Russia, ControlGroup.Blocked, "rutracker.org")!!
            .withoutSite(CheckerCountry.Russia, "https://rutracker.org/")
        assertEquals(listOf("x.com"), settings.edit(russia).blocked)
    }

    @Test
    fun anAddressThatCannotBeCheckedIsNotAdded() {
        assertNull(CheckerSettings().withSite(CheckerCountry.Russia, ControlGroup.Local, "not a host"))
    }

    @Test
    fun theEditsSurviveTheTextFormAndResetForgetsThem() {
        val settings = CheckerSettings(country = CheckerCountry.Russia)
            .withoutSite(CheckerCountry.Russia, "sberbank.ru")
            .withSite(CheckerCountry.Russia, ControlGroup.Local, "rbc.ru")!!
        assertEquals(settings, CheckerSettings.decode(settings.encode()))
        assertEquals(CheckerSettings(country = CheckerCountry.Russia), settings.reset())
    }

    // The services are pinned until the user unpins one; the choice survives a restart and the lists' reset brings
    // them back.
    @Test
    fun aServiceIsUnpinnedAndPinnedAgain() {
        val off = CheckerSettings().withServicePinned("chatgpt", pinned = false)
        assertEquals(false, off.isServicePinned("chatgpt"))
        assertEquals(true, off.isServicePinned("gemini"))
        assertEquals(off, CheckerSettings.decode(off.encode()))
        assertEquals(CheckerSettings(), off.withServicePinned("chatgpt", pinned = true))
        assertEquals(true, off.reset().isServicePinned("chatgpt"))
    }

    // A domain typed in the server search joins the own addresses and is chosen for the next search; a server can
    // only be asked about web addresses.
    @Test
    fun aDomainTypedInTheSearchIsKeptAndChosen() {
        val settings = CheckerSettings(searchServices = setOf("chatgpt")).withSearchAddress(" Example.com ")!!
        assertEquals(listOf("https://example.com/"), settings.custom)
        assertEquals(setOf("chatgpt", "https://example.com/"), settings.searchServices)
        assertEquals(settings, CheckerSettings.decode(settings.encode()))
        assertNull(CheckerSettings().withSearchAddress("1.2.3.4:443"))
        assertNull(CheckerSettings().withSearchAddress("not a host"))
    }

    @Test
    fun anOwnAddressRemovedIsNoLongerChosenForTheSearch() {
        val settings = CheckerSettings().withSearchAddress("example.com")!!.withoutCustom("https://example.com/")
        assertEquals(CheckerSettings(), settings)
    }

    // The servers picked for the search and where it looked last are there when the user comes back.
    @Test
    fun thePickedServersAndTheLastScopeAreKept() {
        val settings = CheckerSettings(searchServers = setOf(4, 9), searchScope = "picked")
        assertEquals(settings, CheckerSettings.decode(settings.encode()))
    }
}

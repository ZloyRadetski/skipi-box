// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools.reachability

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CheckerListsTest {
    @Test
    fun readsTheServices() {
        val services = CheckerLists.parseServices(
            """
            {"version": 3, "services": [
              {"id": "chatgpt", "name": "ChatGPT", "url": "https://chatgpt.com/", "unavailableMarkers": ["unsupported_country"]},
              {"id": "youtube", "name": "YouTube", "url": "https://www.youtube.com/", "future": true}
            ]}
            """,
        )
        assertEquals(3, services?.version)
        assertEquals(listOf("chatgpt", "youtube"), services?.services?.map { it.id })
        assertEquals(listOf("unsupported_country"), services?.services?.first()?.unavailableMarkers)
        assertEquals(emptyList(), services?.services?.last()?.unavailableMarkers)
    }

    @Test
    fun aServiceIsSearchedForAtItsOwnSearchAddressWhenItHasOne() {
        val services = CheckerLists.parseServices(
            """
            {"version": 2, "services": [
              {"id": "claude", "name": "Claude", "url": "https://claude.ai/", "searchUrl": "https://claude.ai/cdn-cgi/trace"},
              {"id": "gemini", "name": "Gemini", "url": "https://gemini.google.com/"}
            ]}
            """,
        )!!.services
        assertEquals(listOf("https://claude.ai/cdn-cgi/trace", "https://gemini.google.com/"), services.map { it.searchAddress })
    }

    @Test
    fun readsACountry() {
        val country = CheckerLists.parseCountry(
            """{"version": 2, "country": "ru", "local": ["ya.ru"], "foreign": ["example.com"], "blocked": ["instagram.com"]}""",
        )
        assertEquals(2, country?.version)
        assertEquals(CheckerCountry.Russia, country?.country)
        assertEquals(listOf("ya.ru"), country?.sites(ControlGroup.Local))
        assertEquals(listOf("example.com"), country?.sites(ControlGroup.Foreign))
        assertEquals(listOf("instagram.com"), country?.sites(ControlGroup.Blocked))
    }

    @Test
    fun aBrokenOrForeignFileIsNotAList() {
        assertNull(CheckerLists.parseServices("<html>rate limited</html>"))
        assertNull(CheckerLists.parseCountry("""{"version": 1, "country": "de", "local": [], "foreign": [], "blocked": []}"""))
        assertNull(CheckerLists.parseServices("""{"version": 1, "services": []}"""))
    }

    @Test
    fun addressesThatCannotBeCheckedAreDropped() {
        val country = CheckerLists.parseCountry(
            """{"version": 1, "country": "ir", "local": ["digikala.com", "not a host"], "foreign": [], "blocked": []}""",
        )
        assertEquals(listOf("digikala.com"), country?.sites(ControlGroup.Local))
    }

    @Test
    fun aNewerListWins() {
        val old = CheckerLists.parseCountry("""{"version": 1, "country": "ru", "local": ["a.ru"], "foreign": [], "blocked": []}""")!!
        val new = CheckerLists.parseCountry("""{"version": 2, "country": "ru", "local": ["b.ru"], "foreign": [], "blocked": []}""")!!
        assertEquals(new, CheckerLists.newer(old, new))
        assertEquals(new, CheckerLists.newer(new, old))
        assertTrue(CheckerLists.newer(old, null) === old)
    }
}

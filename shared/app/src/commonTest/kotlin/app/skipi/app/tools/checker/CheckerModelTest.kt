// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import app.skipi.app.tools.DiagnosticsHttpClient
import features.tools.reachability.CheckAddress
import features.tools.reachability.CheckerCountry
import features.tools.reachability.CheckerSettings
import features.tools.reachability.ProbeResult
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CheckerModelTest {
    private val files = mapOf(
        "services.json" to """{"version": 1, "services": [
            {"id": "chatgpt", "name": "ChatGPT", "url": "https://chatgpt.com/"},
            {"id": "gemini", "name": "Gemini", "url": "https://gemini.google.com/"}]}""",
        "ru.json" to """{"version": 1, "country": "ru", "local": ["ya.ru"], "foreign": ["example.com"], "blocked": ["x.com"]}""",
        "ir.json" to """{"version": 1, "country": "ir", "local": ["digikala.com"], "foreign": ["example.com"], "blocked": ["x.com"]}""",
        "cn.json" to """{"version": 1, "country": "cn", "local": ["baidu.com"], "foreign": ["example.com"], "blocked": ["x.com"]}""",
    )

    private class MemoryStore : CheckerListStore {
        val files = mutableMapOf<String, String>()
        override fun read(name: String) = files[name]
        override fun write(name: String, text: String) {
            files[name] = text
        }
    }

    private class Harness(
        val scope: TestScope,
        val store: MemoryStore = MemoryStore(),
        var detected: String? = "IR",
    ) {
        val probed = mutableListOf<String>()
        val searched = mutableListOf<String>()
        var detections = 0
    }

    private fun model(h: Harness) = CheckerModel(
        scope = h.scope,
        repository = CheckerListRepository({ files.getValue(it) }, h.store, DiagnosticsHttpClient { _, _ -> null }),
        store = h.store,
        environment = {
            CheckerEnvironment(
                probe = ReachabilityProbe { address, _ -> h.probed += address.host; ProbeResult.Answered(200, "", 10) },
                tunnel = true,
            )
        },
        serverProbe = ServerUrlProbe { _, url -> h.searched += url; 50 },
        connectivityUrl = { "https://alive.test/" },
        detectCountry = { h.detections++; h.detected },
    )

    @Test
    fun theFirstCheckTakesTheCountryOfTheDirectAddressAndKeepsIt() = runTest {
        val h = Harness(TestScope(StandardTestDispatcher(testScheduler)))
        val model = model(h)
        model.startCheck()
        testScheduler.advanceUntilIdle()

        assertEquals(CheckerCountry.Iran, model.check.state.value.report?.country)
        assertEquals(CheckerCountry.Iran, CheckerSettings.decode(h.store.files.getValue(CheckerModel.SettingsFile)).country)
        assertTrue("digikala.com" in h.probed)

        model.startCheck()
        testScheduler.advanceUntilIdle()
        assertEquals(1, h.detections)
    }

    @Test
    fun anUnknownDirectCountryFallsBackToRussiaWithoutKeepingIt() = runTest {
        val h = Harness(TestScope(StandardTestDispatcher(testScheduler)), detected = "DE")
        val model = model(h)
        model.startCheck()
        testScheduler.advanceUntilIdle()

        assertEquals(CheckerCountry.Russia, model.check.state.value.report?.country)
        assertNull(model.settings.value.country)
    }

    @Test
    fun settingsAreSavedAndReadBack() = runTest {
        val h = Harness(TestScope(StandardTestDispatcher(testScheduler)))
        model(h).updateSettings { it.copy(country = CheckerCountry.China).withEnabled("gemini", enabled = false) }

        val again = model(h)
        assertEquals(CheckerCountry.China, again.settings.value.country)
        assertTrue(!again.settings.value.isEnabled("gemini"))
    }

    @Test
    fun theListsOfTheChosenCountryAreOffered() = runTest {
        val h = Harness(TestScope(StandardTestDispatcher(testScheduler)))
        val model = model(h)
        model.updateSettings { it.copy(country = CheckerCountry.China) }
        model.loadLists()
        testScheduler.advanceUntilIdle()

        val lists = model.lists.value
        assertEquals(listOf("chatgpt", "gemini"), lists?.services?.map { it.id })
        assertEquals(listOf("baidu.com"), lists?.country?.local)
    }

    @Test
    fun aSearchLooksForTheChosenServicesAndOwnWebAddresses() = runTest {
        val h = Harness(TestScope(StandardTestDispatcher(testScheduler)))
        val model = model(h)
        model.startSearch(serverIds = listOf(7), serviceIds = setOf("gemini"), custom = listOf("https://my.example.org/", "1.2.3.4:443"))
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("https://alive.test/", "https://gemini.google.com/", "https://my.example.org/"), h.searched)
        assertEquals(listOf(ServerSearchResult(7, SearchOutcome.Fits(50))), model.search.state.value.results)
        assertEquals(setOf("gemini"), model.settings.value.searchServices)
    }

    @Test
    fun onlyWebAddressesCanBeSearchedFor() {
        assertTrue(CheckerModel.searchable(CheckAddress.parse("example.org")!!))
        assertTrue(!CheckerModel.searchable(CheckAddress.parse("1.2.3.4:443")!!))
    }
}

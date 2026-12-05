// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import app.skipi.app.tools.DiagnosticsHttpClient
import features.tools.reachability.CheckerCountry
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CheckerListRepositoryTest {
    private fun ru(version: Int, site: String) =
        """{"version": $version, "country": "ru", "local": ["$site"], "foreign": [], "blocked": []}"""

    private fun services(version: Int, id: String) =
        """{"version": $version, "services": [{"id": "$id", "name": "$id", "url": "https://$id.com/"}]}"""

    private val bundled = mapOf(
        "services.json" to services(1, "chatgpt"),
        "ru.json" to ru(1, "ya.ru"),
        "ir.json" to """{"version": 1, "country": "ir", "local": ["digikala.com"], "foreign": [], "blocked": []}""",
        "cn.json" to """{"version": 1, "country": "cn", "local": ["baidu.com"], "foreign": [], "blocked": []}""",
    )

    private class MemoryStore : CheckerListStore {
        val files = mutableMapOf<String, String>()
        override fun read(name: String): String? = files[name]
        override fun write(name: String, text: String) {
            files[name] = text
        }
    }

    private fun repository(store: CheckerListStore, remote: Map<String, String?> = emptyMap()) = CheckerListRepository(
        bundled = { name -> bundled.getValue(name) },
        store = store,
        http = DiagnosticsHttpClient { url, _ -> remote[url.substringAfterLast('/')] },
    )

    @Test
    fun theShippedListsAreUsedUntilANewerOneIsSaved() = runTest {
        val store = MemoryStore()
        assertEquals(listOf("ya.ru"), repository(store).country(CheckerCountry.Russia).local)

        store.files["ru.json"] = ru(2, "vk.com")
        assertEquals(listOf("vk.com"), repository(store).country(CheckerCountry.Russia).local)

        // An app update can ship lists newer than the saved download.
        store.files["ru.json"] = ru(0, "old.ru")
        assertEquals(listOf("ya.ru"), repository(store).country(CheckerCountry.Russia).local)
    }

    @Test
    fun anUpdateSavesOnlyNewerFilesThatRead() = runTest {
        val store = MemoryStore()
        val result = repository(
            store,
            remote = mapOf(
                "services.json" to services(2, "gemini"),
                "ru.json" to ru(1, "same.ru"),
                "ir.json" to "<html>blocked</html>",
                "cn.json" to null,
            ),
        ).update()

        assertEquals(1, result.updated)
        assertTrue(result.failed)
        assertEquals(setOf("services.json"), store.files.keys)
        assertEquals(listOf("gemini"), repository(store).services().services.map { it.id })
    }

    @Test
    fun anUpdateWithNothingNewIsNotAFailure() = runTest {
        val result = repository(MemoryStore(), remote = bundled).update()
        assertEquals(0, result.updated)
        assertFalse(result.failed)
    }

    @Test
    fun listsAreDownloadedFromTheRepository() = runTest {
        val asked = mutableListOf<String>()
        CheckerListRepository(
            bundled = { bundled.getValue(it) },
            store = MemoryStore(),
            http = DiagnosticsHttpClient { url, _ -> asked += url; null },
        ).update()
        assertTrue(asked.all { it.startsWith("https://raw.githubusercontent.com/ZloyRadetski/skipi-box/main/checker-lists/") }, "$asked")
        assertEquals(4, asked.size)
    }
}

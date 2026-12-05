// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools.reachability

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The lists the app downloads and the copy it ships are the same files, and every entry in them is usable. */
class CheckerListFilesTest {
    private val repository = File("../../checker-lists")
    private val bundled = File("../ui/src/commonMain/composeResources/files/checker")

    private val files = listOf(CheckerLists.ServicesFile) + CheckerCountry.entries.map(CheckerLists::countryFile)

    @Test
    fun theShippedCopyMatchesTheRepository() {
        for (name in files) {
            assertEquals(File(repository, name).readText().normalized(), File(bundled, name).readText().normalized(), name)
        }
    }

    @Test
    fun everyEntryIsRead() {
        val text = File(repository, CheckerLists.ServicesFile).readText()
        val services = assertNotNull(CheckerLists.parseServices(text))
        assertEquals(Regex("\"id\"").findAll(text).count(), services.services.size)

        for (country in CheckerCountry.entries) {
            val raw = File(repository, CheckerLists.countryFile(country)).readText()
            val list = assertNotNull(CheckerLists.parseCountry(raw), country.code)
            assertEquals(country, list.country)
            for (group in ControlGroup.entries) {
                assertTrue(list.sites(group).size >= 4, "${country.code} ${group.name} needs enough sites for a verdict")
            }
            val all = ControlGroup.entries.flatMap(list::sites)
            assertEquals(Regex("\"[^\"]+\\.[a-z]+\"").findAll(raw).count(), all.size, "${country.code}: an entry was dropped")
        }
    }

    private fun String.normalized() = replace("\r\n", "\n").trim()
}

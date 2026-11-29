// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import app.skipi.app.model.ProxyServerCatalog
import features.proxy.server.model.Masque
import features.proxy.server.model.NaiveProxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** A server that arrives in a deep link passes the same full check as an imported NaiveProxy or MASQUE link. */
class ImportedSkipiServerValidationTest {
    private val catalog = ProxyServerCatalog(servers = emptyList(), nextServerId = 4, selectedServerId = 0)

    @Test
    fun aNaiveLinkWithUnsafeSettingsIsRefused() {
        listOf(
            "insecure-concurrency=999999",
            "insecure-concurrency=0",
            "extra-headers=Host%3A%20other.example.com",
            "extra-headers=Bad%20Name%3A%20v",
        ).forEach { query ->
            assertFailsWith<IllegalArgumentException>(query) {
                catalog.withImportedSkipiServer("naive+https://alice:pw@naive.example.com:443?$query#Edge")
            }
        }
    }

    @Test
    fun aMasqueLinkWithUnsafeHeadersIsRefused() {
        listOf(
            "%7B%22Host%22%3A%22other.example.com%22%7D",
            "%7B%22X-Token%22%3A1%7D",
            "%7B%22X-Token%22%3A%22a%5Cr%5Cnb%22%7D",
        ).forEach { headers ->
            assertFailsWith<IllegalArgumentException>(headers) {
                catalog.withImportedSkipiServer("masque://alice:pw@masque.example.com:443?headers=$headers#Edge")
            }
        }
    }

    @Test
    fun validNaiveAndMasqueLinksAreImportedAndSelected() {
        val naive = catalog.withImportedSkipiServer(
            "naive+https://alice:pw@naive.example.com:443?insecure-concurrency=4#Edge",
        )
        val masque = catalog.withImportedSkipiServer("masque://alice:pw@masque.example.com:443")

        assertIs<NaiveProxy>(naive.servers.single().server)
        assertIs<Masque>(masque.servers.single().server)
        assertEquals(4, naive.selectedServerId)
        assertEquals(5, masque.nextServerId)
    }
}

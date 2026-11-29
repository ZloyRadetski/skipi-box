// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.net.URI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** REQ-12: only vetted links reach the system's URI handlers; a release page must also be on GitHub. */
class DesktopBrowseGuardTest {
    @Test
    fun browseRefusesUnsafeLinksAndSaysSo() {
        listOf(
            "file:///C:/Windows/System32/calc.exe",
            "http://example.com/page",
            "javascript:alert(1)",
            "ms-settings:privacy",
            "https://user:password@example.com/page",
        ).forEach { link ->
            val opened = mutableListOf<URI>()
            val messages = mutableListOf<String>()

            browse(link, onMessage = { messages += it }, open = { opened += it })

            assertEquals(emptyList<URI>(), opened, "$link was handed to the system")
            assertTrue(messages.single().isNotBlank())
        }
    }

    @Test
    fun browseOpensAnHttpsLink() {
        val opened = mutableListOf<URI>()

        browse("https://example.com/page", onMessage = {}, open = { opened += it })

        assertEquals(listOf(URI("https://example.com/page")), opened)
    }

    @Test
    fun aReleasePageOutsideGitHubIsRefused() {
        listOf(
            "https://example.com/releases",
            "https://github.com.example.com/releases",
            "http://github.com/example/releases",
            "file:///tmp/setup.exe",
        ).forEach { link ->
            val opened = mutableListOf<URI>()
            val messages = mutableListOf<String>()

            browseReleasePage(link, onMessage = { messages += it }, open = { opened += it })

            assertEquals(emptyList<URI>(), opened, "$link was handed to the system")
            assertTrue(messages.single().isNotBlank())
        }
    }

    @Test
    fun aGitHubReleasePageOpens() {
        val opened = mutableListOf<URI>()
        val link = "https://github.com/example/example/releases/tag/v1.0.0"

        browseReleasePage(link, onMessage = {}, open = { opened += it })

        assertEquals(listOf(URI(link)), opened)
    }
}

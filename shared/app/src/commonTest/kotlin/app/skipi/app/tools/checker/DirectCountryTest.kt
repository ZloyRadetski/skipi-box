// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import app.skipi.app.tools.DiagnosticsHttpClient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DirectCountryTest {
    @Test
    fun theCountryCodeOfTheAddressIsRead() = runTest {
        val http = DiagnosticsHttpClient { url, _ ->
            assertEquals("https://ipwho.is", url)
            """{"ip":"5.6.7.8","success":true,"country":"Iran","country_code":"IR"}"""
        }
        assertEquals("IR", directCountryCode(http))
    }

    @Test
    fun noAnswerOrAFailedLookupIsNoCountry() = runTest {
        assertNull(directCountryCode(DiagnosticsHttpClient { _, _ -> null }))
        assertNull(directCountryCode(DiagnosticsHttpClient { _, _ -> """{"success":false}""" }))
    }
}

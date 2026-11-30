// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import app.skipi.app.model.SubscriptionPreferences
import features.subscription.DefaultSubscriptionExpiryReminders
import kotlin.test.Test
import kotlin.test.assertEquals

class SubscriptionStateMappingTest {
    private val stored = SubscriptionPreferences(
        pingMode = 1,
        pingUrl = "https://example.com/ping",
        pingTimeoutMillis = "4000",
        pingConcurrency = 6,
        userAgents = listOf("agent/1"),
        deviceHeadersEnabled = false,
        fetchTimeoutSeconds = 45,
        expiryNotificationsEnabled = true,
        expiryReminders = DefaultSubscriptionExpiryReminders,
    )

    @Test
    fun theScreenShowsTheStoredChoicesAndTheGivenPingLine() {
        assertEquals(
            SubscriptionSettingsState(
                fetchTimeoutSeconds = 45,
                deviceHeadersEnabled = false,
                expiryNotificationsEnabled = true,
                expiryReminders = DefaultSubscriptionExpiryReminders,
                pingSummary = "HTTP · 4 s",
            ),
            stored.toSubscriptionSettingsState("HTTP · 4 s"),
        )
    }

    @Test
    fun theScreenWritesOnlyWhatItShows() {
        val state = stored.toSubscriptionSettingsState("line").copy(
            fetchTimeoutSeconds = 15,
            deviceHeadersEnabled = true,
            expiryNotificationsEnabled = false,
            expiryReminders = emptyList(),
        )

        assertEquals(
            stored.copy(
                fetchTimeoutSeconds = 15,
                deviceHeadersEnabled = true,
                expiryNotificationsEnabled = false,
                expiryReminders = emptyList(),
            ),
            stored.withSubscriptionSettingsState(state),
        )
    }
}

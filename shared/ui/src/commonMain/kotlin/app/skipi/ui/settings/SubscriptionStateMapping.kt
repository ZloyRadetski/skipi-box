// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.settings

import app.skipi.app.model.SubscriptionPreferences

/** The subscription screen's state; each client words [pingSummary] itself. */
fun SubscriptionPreferences.toSubscriptionSettingsState(pingSummary: String) = SubscriptionSettingsState(
    fetchTimeoutSeconds = fetchTimeoutSeconds,
    deviceHeadersEnabled = deviceHeadersEnabled,
    expiryNotificationsEnabled = expiryNotificationsEnabled,
    expiryReminders = expiryReminders,
    pingSummary = pingSummary,
)

/** The stored preferences with the subscription screen's choices written in. */
fun SubscriptionPreferences.withSubscriptionSettingsState(state: SubscriptionSettingsState) = copy(
    fetchTimeoutSeconds = state.fetchTimeoutSeconds,
    deviceHeadersEnabled = state.deviceHeadersEnabled,
    expiryNotificationsEnabled = state.expiryNotificationsEnabled,
    expiryReminders = state.expiryReminders,
)

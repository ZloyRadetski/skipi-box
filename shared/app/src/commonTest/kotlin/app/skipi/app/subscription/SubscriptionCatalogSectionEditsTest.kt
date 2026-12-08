// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.subscription

import app.skipi.app.model.SubscriptionCatalog
import app.skipi.app.model.SubscriptionRecord
import features.subscription.SubscriptionSectionEdits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class SubscriptionCatalogSectionEditsTest {
    private fun record(id: Int) = SubscriptionRecord(
        id = id, title = "S$id", url = "", userAgent = "", updateInterval = "", hwid = "", ageSecretKey = "",
        updateViaProxy = false, autoOverrideRules = true, builtIn = false, notifyOnExpiry = true, customExpiryReminders = null,
    )

    @Test
    fun theEditsGoToTheirSubscriptionOnly() {
        val edits = SubscriptionSectionEdits(hidden = setOf("yt"))
        val catalog = SubscriptionCatalog(subscriptions = listOf(record(1), record(2)))

        val next = catalog.withSectionEdits(2, edits)

        assertEquals(SubscriptionSectionEdits(), next.subscriptions[0].sectionEdits)
        assertEquals(edits, next.subscriptions[1].sectionEdits)
        assertSame(catalog, catalog.withSectionEdits(9, edits))
    }

    @Test
    fun savingTheSubscriptionsSettingsKeepsItsSectionChanges() {
        val edits = SubscriptionSectionEdits(hidden = setOf("yt"), order = listOf("gov"), followProvider = false)
        val catalog = SubscriptionCatalog(subscriptions = listOf(record(1).copy(sectionEdits = edits)))
        // The editor knows only the switch, not the changes.
        val draft = record(1).copy(title = "Renamed", sectionEdits = SubscriptionSectionEdits(followProvider = false))

        val saved = SubscriptionCatalogOperations.saveEditor(catalog, app.skipi.app.model.ProxyServerCatalog(), draft)

        assertEquals("Renamed", saved.savedSubscription?.title)
        assertEquals(edits, saved.savedSubscription?.sectionEdits)
    }

    @Test
    fun turningOnTheProvidersLayoutInTheSettingsDeletesTheSectionChanges() {
        val edits = SubscriptionSectionEdits(hidden = setOf("yt"), expanded = mapOf("gov" to false), followProvider = false)
        val catalog = SubscriptionCatalog(subscriptions = listOf(record(1).copy(sectionEdits = edits)))

        val saved = SubscriptionCatalogOperations.saveEditor(catalog, app.skipi.app.model.ProxyServerCatalog(), record(1))

        assertEquals(SubscriptionSectionEdits(expanded = mapOf("gov" to false)), saved.savedSubscription?.sectionEdits)
    }
}

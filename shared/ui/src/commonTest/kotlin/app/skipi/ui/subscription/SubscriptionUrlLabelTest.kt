// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.subscription

import app.skipi.ui.resources.Res
import app.skipi.ui.resources.subscription_url
import app.skipi.ui.resources.subscription_url_empty
import kotlin.test.Test
import kotlin.test.assertEquals

class SubscriptionUrlLabelTest {
    @Test
    fun theHintAboutManualGroupsShowsOnlyInAnEmptyField() {
        assertEquals(Res.string.subscription_url_empty, subscriptionUrlLabel(""))
        assertEquals(Res.string.subscription_url_empty, subscriptionUrlLabel("  "))
        assertEquals(Res.string.subscription_url, subscriptionUrlLabel("https://example.com/sub"))
    }
}

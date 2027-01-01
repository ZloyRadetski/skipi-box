// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.onboarding

import app.skipi.ui.onboarding.OnboardingImportResult
import features.proxy.server.usecase.ProxyServerListSubscriptionFailure
import features.proxy.server.usecase.ProxyServerListSubscriptionUpdateResult
import features.subscription.SubscriptionInstallResult
import org.junit.Test
import org.junit.Assert.assertEquals

class OnboardingImportResultTest {
    /** The subscription is saved before it is fetched, so "added" used to be shown for one that never loaded. */
    @Test
    fun aSubscriptionThatCouldNotBeFetchedIsNotReportedAsAdded() {
        val result = SubscriptionInstallResult(
            updateResult = ProxyServerListSubscriptionUpdateResult(
                updates = emptyList(),
                failures = listOf(ProxyServerListSubscriptionFailure(groupId = 1, error = IllegalStateException("no route"))),
                updatedAtMillis = 0,
            ),
            existingGroupName = null,
        ).toOnboardingImportResult(groups = emptyList(), fallbackMessage = "nothing")

        assertEquals(OnboardingImportResult.Failed("no route"), result)
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.subscription

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A caller must say how the URLs a downloaded document names are fetched. A default that reuses the fetcher of the
 * typed URL would silently drop the private-address guard, so neither entry point may declare any default argument
 * (Kotlin compiles one into a `$default` method).
 */
class SubscriptionRefreshFetcherContractTest {
    @Test
    fun loadingARefreshHasNoDefaultAutomaticResourceFetcher() {
        assertNoDefaults("SubscriptionRefreshOperationKt", "loadSubscriptionRefresh")
    }

    @Test
    fun refreshingASubscriptionHasNoDefaultAutomaticResourceFetcher() {
        assertNoDefaults("SubscriptionRefreshCommitKt", "refreshSubscription")
    }

    private fun assertNoDefaults(file: String, function: String) {
        val methods = Class.forName("app.skipi.app.subscription.$file").declaredMethods.map { it.name }

        assertEquals(listOf(function), methods.filter { it == function || it == "$function\$default" })
    }
}

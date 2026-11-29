// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.R
import app.SubscriptionGroupState

internal fun SubscriptionGroupState.subscriptionTrafficSummary(): String? {
    return features.subscription.subscriptionTrafficSummary(
        trafficUploadBytes,
        trafficDownloadBytes,
        trafficTotalBytes,
    )
}

internal fun SubscriptionGroupState.subscriptionTrafficProgress(): Float? {
    return features.subscription.subscriptionTrafficProgress(
        trafficUploadBytes,
        trafficDownloadBytes,
        trafficTotalBytes,
    )
}

@Composable
internal fun SubscriptionGroupState.subscriptionExpirySummary(): String? {
    val days = subscriptionExpiryDays(trafficExpireAtSeconds, System.currentTimeMillis()) ?: return null
    return stringResource(R.string.subscription_provider_days_remaining, days)
}

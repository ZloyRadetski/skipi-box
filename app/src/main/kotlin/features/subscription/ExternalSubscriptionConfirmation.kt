// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import features.config.hostOrEmpty

/** The host the confirmation dialog shows before an externally supplied subscription is installed. */
internal fun externalSubscriptionConfirmationTarget(url: String): String = url.hostOrEmpty()

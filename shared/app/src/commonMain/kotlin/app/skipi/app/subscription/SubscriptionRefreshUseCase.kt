// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.subscription

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Platform boundary for loading and decoding one subscription refresh. */
fun interface SubscriptionRefreshLoader<Request, Update> {
    suspend fun load(request: Request): Update
}

data class SubscriptionRefreshFailure<Request>(
    val request: Request,
    val error: Throwable,
)

data class SubscriptionRefreshBatchResult<Request, Update>(
    val updates: List<Update>,
    val failures: List<SubscriptionRefreshFailure<Request>>,
    val updatedAtMillis: Long,
)

/** Upper bound of subscriptions fetched at the same time in one bulk refresh. */
const val MAX_CONCURRENT_SUBSCRIPTION_REFRESHES = 10

/**
 * Loads requests concurrently (at most [MAX_CONCURRENT_SUBSCRIPTION_REFRESHES] at a time,
 * the rest wait for a free slot) while keeping failures isolated to their request.
 * Results keep the request order.
 */
suspend fun <Request, Update> refreshSubscriptions(
    requests: List<Request>,
    loader: SubscriptionRefreshLoader<Request, Update>,
    updatedAtMillis: () -> Long,
): SubscriptionRefreshBatchResult<Request, Update> = coroutineScope {
    val slots = Semaphore(MAX_CONCURRENT_SUBSCRIPTION_REFRESHES)
    val results = requests.map { request ->
        async {
            slots.withPermit {
                request to try {
                    Result.success(loader.load(request))
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    Result.failure(error)
                }
            }
        }
    }.awaitAll()

    SubscriptionRefreshBatchResult(
        updates = results.mapNotNull { (_, result) -> result.getOrNull() },
        failures = results.mapNotNull { (request, result) ->
            result.exceptionOrNull()?.let { error -> SubscriptionRefreshFailure(request, error) }
        },
        updatedAtMillis = updatedAtMillis(),
    )
}

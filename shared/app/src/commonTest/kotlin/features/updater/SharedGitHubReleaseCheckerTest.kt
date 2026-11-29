// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.updater

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SharedGitHubReleaseCheckerTest {
    private val current = CurrentAppVersion("0.5.0", 578)

    @Test
    fun asksForTheChannelAndPassesTheETagToTheReleaseList() = runTest {
        val asked = mutableListOf<String>()
        val checker = SharedGitHubReleaseChecker(
            current = current,
            manifestOffer = { _, _ -> error("there is no manifest") },
            releaseOffer = { _, _, _ -> error("the list was not modified") },
            fetchManifest = { channel -> asked += "manifest $channel"; null },
            fetchReleases = { channel, eTag -> asked += "releases $channel $eTag"; ReleaseListResponse.NotModified },
        )

        assertEquals(UpdateCheckResult.NotModified, checker.check(AppUpdateChannel.Nightly, ifNoneMatch = "tag"))
        assertEquals(listOf("manifest Nightly", "releases Nightly tag"), asked)
    }

    @Test
    fun aMalformedReleaseListIsAFailedCheck() = runTest {
        val checker = SharedGitHubReleaseChecker(
            current = current,
            manifestOffer = { _, _ -> null },
            releaseOffer = { _, _, _ -> error("the body is not a release") },
            fetchManifest = { null },
            fetchReleases = { _, _ -> ReleaseListResponse.Ok(body = "<html>", eTag = null) },
        )

        assertEquals(UpdateCheckResult.Failed, checker.check(AppUpdateChannel.Stable))
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.tools.reachability

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReachabilityPolicyTest {
    private fun score(reached: Int, total: Int) = GroupScore(reached, total)

    @Test
    fun everythingOpenMeansNoBlocking() {
        assertEquals(NetworkVerdict.Open, ReachabilityPolicy.verdict(score(5, 5), score(6, 6), score(4, 4)))
    }

    @Test
    fun foreignSitesOpenButKnownBlockedClosedIsABlacklist() {
        assertEquals(NetworkVerdict.Blacklist, ReachabilityPolicy.verdict(score(5, 5), score(6, 6), score(0, 4)))
    }

    @Test
    fun onlyLocalSitesOpenLooksLikeAWhitelist() {
        assertEquals(NetworkVerdict.Whitelist, ReachabilityPolicy.verdict(score(4, 5), score(0, 6), score(0, 4)))
    }

    @Test
    fun nothingOpenIsNoInternet() {
        assertEquals(NetworkVerdict.NoInternet, ReachabilityPolicy.verdict(score(0, 5), score(0, 6), score(0, 4)))
    }

    @Test
    fun foreignOpenWhileLocalClosedIsUnclear() {
        assertEquals(NetworkVerdict.Unclear, ReachabilityPolicy.verdict(score(0, 5), score(6, 6), score(4, 4)))
    }

    @Test
    fun aGroupCountsAsOpenWhenAtLeastHalfAnswers() {
        // One foreign site down out of six is noise, not a whitelist.
        assertEquals(NetworkVerdict.Open, ReachabilityPolicy.verdict(score(5, 5), score(3, 6), score(2, 4)))
        assertEquals(NetworkVerdict.Whitelist, ReachabilityPolicy.verdict(score(5, 5), score(2, 6), score(0, 4)))
    }

    @Test
    fun aCountryWithoutKnownBlockedSitesCannotShowABlacklist() {
        assertEquals(NetworkVerdict.Open, ReachabilityPolicy.verdict(score(5, 5), score(6, 6), score(0, 0)))
    }

    private val chatGpt = CheckerService(
        id = "chatgpt",
        name = "ChatGPT",
        url = "https://chatgpt.com/",
        unavailableMarkers = listOf("unsupported_country"),
    )

    @Test
    fun aServiceThatAnswersIsAvailable() {
        assertEquals(ServiceStatus.Available, ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Answered(200, "<html>", 120)))
        assertEquals(ServiceStatus.Available, ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Answered(302, "", 120)))
    }

    @Test
    fun aServiceRefusingTheRegionIsRegionLocked() {
        assertEquals(ServiceStatus.RegionLocked, ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Answered(451, "", 90)))
        assertEquals(
            ServiceStatus.RegionLocked,
            ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Answered(200, """{"cf_details":"Unsupported_Country"}""", 90)),
        )
        assertEquals(
            ServiceStatus.RegionLocked,
            ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Answered(403, """{"error":{"code":"unsupported_country"}}""", 90)),
        )
    }

    @Test
    fun aRefusalWithoutARegionMarkIsABotCheckAndTheServiceWorks() {
        // Cloudflare and the like answer a script with 403, 429 or 503; a browser gets through.
        val challenge = "<!DOCTYPE html><html><head><title>Just a moment...</title>"
        assertEquals(ServiceStatus.Available, ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Answered(403, challenge, 90)))
        assertEquals(ServiceStatus.Available, ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Answered(403, "", 90)))
        assertEquals(ServiceStatus.Available, ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Answered(429, "", 90)))
        assertEquals(ServiceStatus.Available, ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Answered(503, challenge, 90)))
    }

    @Test
    fun aServiceThatCannotBeReachedOrFailsIsUnreachable() {
        assertEquals(ServiceStatus.Unreachable, ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Failed(ProbeStage.Tls)))
        assertEquals(ServiceStatus.Unreachable, ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Answered(502, "", 90)))
    }

    @Test
    fun aDelayOnlyProbeTellsWhetherTheServiceWorks() {
        // A server that is not connected can only be measured: an answer is all it says.
        assertEquals(ServiceStatus.Available, ReachabilityPolicy.serviceStatus(chatGpt, ProbeResult.Connected(80)))
    }

    @Test
    fun anySiteAnswerMeansTheSiteIsReachable() {
        assertTrue(ReachabilityPolicy.reached(ProbeResult.Answered(404, "", 10)))
        assertTrue(ReachabilityPolicy.reached(ProbeResult.Connected(10)))
        assertFalse(ReachabilityPolicy.reached(ProbeResult.Failed(ProbeStage.Dns)))
    }

    @Test
    fun theCountryOfTheDirectAddressPicksTheList() {
        assertEquals(CheckerCountry.Russia, CheckerCountry.fromIsoCode("ru"))
        assertEquals(CheckerCountry.Iran, CheckerCountry.fromIsoCode("IR"))
        assertEquals(CheckerCountry.China, CheckerCountry.fromIsoCode("CN"))
        assertEquals(null, CheckerCountry.fromIsoCode("DE"))
    }
}

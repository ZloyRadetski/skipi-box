// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.ui.onboarding.OnboardingImportResult
import features.proxy.server.model.ProxyServer
import features.subscription.StoredSubscription
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class DesktopOnboardingImportTest {
    private val url = "https://sub.example.com/abc"
    private val link = "vless://8b4a2b20-c533-4d13-a3e0-bb0a8d7eb9c6@edge.example:443#Edge"
    private var servers = DesktopServerLibrary()
    private var subscriptions = DesktopSubscriptionLibrary()

    private fun run(
        text: String,
        explicit: Boolean = true,
        install: () -> Result<String> = { error("not a subscription") },
        importText: () -> Result<String> = { error("not a server") },
    ) = runBlocking {
        importOnDesktopOnboarding(text, explicit, { install() }, { importText() }, { servers }, { subscriptions })
    }

    private fun addServer(subscriptionId: Int?) {
        val added = DesktopServerLibraries.add(servers, ProxyServer.parse(link))
        servers = added.copy(servers = added.servers.dropLast(1) + added.servers.last().copy(subscriptionId = subscriptionId))
    }

    @Test
    fun aLoadedSubscriptionIsNamedWithItsServers() {
        val result = run(url, install = {
            // The provider moved the subscription to another domain while it was loaded.
            subscriptions = DesktopSubscriptionLibrary(subscriptions = listOf(StoredSubscription(id = 4, url = "https://new.example.net/abc", name = "Provider")))
            addServer(4)
            addServer(4)
            Result.success("done")
        })

        assertEquals(OnboardingImportResult.Subscription("Provider", 2), result)
    }

    @Test
    fun aSubscriptionThatDidNotLoadIsAFailureWithItsReason() {
        val result = run(url, install = {
            subscriptions = DesktopSubscriptionLibrary(subscriptions = listOf(StoredSubscription(id = 4, url = url, name = "Provider")))
            Result.success("HTTP 404")
        })

        assertEquals(OnboardingImportResult.Failed("HTTP 404"), result)
    }

    @Test
    fun aServerLinkIsReportedByTheServersName() {
        assertEquals(OnboardingImportResult.Servers(listOf("Edge")), run(link, importText = { addServer(null); Result.success("done") }))
    }

    @Test
    fun anEmptyClipboardIsAnAnswerOnlyToSomeoneWhoAsked() {
        assertIs<OnboardingImportResult.Failed>(run(" "))
        assertNull(run(" ", explicit = false))
    }
}

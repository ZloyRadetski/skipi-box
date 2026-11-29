// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import kotlin.test.Test
import kotlin.test.assertEquals

class SkipiDeepLinkPolicyTest {
    @Test
    fun linksThatAddServersOrConfigsNeedTheUsersConfirmation() {
        assertEquals(
            DeepLinkGate.NeedsConfirmation,
            SkipiDeepLink.Subscription("https://example.test/sub").gate(),
        )
        assertEquals(
            DeepLinkGate.NeedsConfirmation,
            SkipiDeepLink.ManualServer("vless://uuid@example.test:443").gate(),
        )
        assertEquals(
            DeepLinkGate.NeedsConfirmation,
            SkipiDeepLink.TrafficConfig(content = "{}", activate = true).gate(),
        )
    }

    @Test
    fun connectionControlLinksNeedAutomationToBeEnabled() {
        assertEquals(DeepLinkGate.NeedsAutomationEnabled, SkipiDeepLink.Connect.gate())
        assertEquals(DeepLinkGate.NeedsAutomationEnabled, SkipiDeepLink.Disconnect.gate())
        assertEquals(DeepLinkGate.NeedsAutomationEnabled, SkipiDeepLink.Toggle.gate())
        assertEquals(DeepLinkGate.NeedsAutomationEnabled, SkipiDeepLink.Close.gate())
    }

    @Test
    fun openingTheAppIsAlwaysAllowed() {
        assertEquals(DeepLinkGate.Allowed, SkipiDeepLink.Open.gate())
    }

    @Test
    fun confirmationNamesTheHostThatWillBeContactedOrImported() {
        assertEquals(
            "example.test",
            SkipiDeepLink.Subscription("https://user:pw@example.test:8443/path?token=1").confirmationTarget(),
        )
        assertEquals(
            "example.test",
            SkipiDeepLink.ManualServer("vless://uuid@example.test:443?security=tls#name").confirmationTarget(),
        )
        assertEquals(
            "config.example.test",
            SkipiDeepLink.TrafficConfig(
                content = "https://config.example.test/rules.json",
                activate = false,
            ).confirmationTarget(),
        )
    }

    @Test
    fun inlineConfigContentHasNoHostToShow() {
        assertEquals(
            "",
            SkipiDeepLink.TrafficConfig(content = "{\"rules\":[]}", activate = true).confirmationTarget(),
        )
    }

    @Test
    fun aThemeLinkNeedsConfirmationAndNamesTheThemeNotAHost() {
        val link = SkipiDeepLink.Theme(
            CustomThemeShare(
                name = "Night harbour",
                dark = true,
                accent = 0xFF3B82F6,
                background = 0xFF081427,
                surface = 0xFF102443,
                surfaceVariant = 0xFF18345E,
                text = 0xFFE7F1FF,
                textSecondary = 0xFFB2C8EA,
            ),
        )

        assertEquals(DeepLinkGate.NeedsConfirmation, link.gate())
        assertEquals("Night harbour", link.confirmationTarget())
    }

    @Test
    fun inlineConfigWithACarriageReturnIsNotShownAsAHost() {
        listOf(
            "https://trusted.example.com/\r[Rule]\rFINAL,DIRECT",
            "https://trusted.example.com/\r\n[Rule]\r\nFINAL,DIRECT",
        ).forEach { content ->
            assertEquals("", SkipiDeepLink.TrafficConfig(content = content, activate = true).confirmationTarget())
        }
    }

    @Test
    fun legacyBase64ServerLinksNameTheirRealHost() {
        // aes-256-gcm:secret-password@192.0.2.10:8388
        val shadowsocks = "ss://YWVzLTI1Ni1nY206c2VjcmV0LXBhc3N3b3JkQDE5Mi4wLjIuMTA6ODM4OA==#Legacy"
        // A legacy vmess JSON whose "add" is vmess.example.com
        val vmess = "vmess://eyJ2IjoiMiIsInBzIjoiTGVnYWN5IiwiYWRkIjoidm1lc3MuZXhhbXBsZS5jb20iLCJwb3J0IjoiNDQzIiwi" +
            "aWQiOiIxMTExMTExMS0yMjIyLTMzMzMtNDQ0NC01NTU1NTU1NTU1NTUiLCJhaWQiOiIwIiwibmV0IjoidGNwIiwidHlwZSI6" +
            "Im5vbmUifQ=="

        assertEquals("192.0.2.10", SkipiDeepLink.ManualServer(shadowsocks).confirmationTarget())
        assertEquals("vmess.example.com", SkipiDeepLink.ManualServer(vmess).confirmationTarget())
    }
}

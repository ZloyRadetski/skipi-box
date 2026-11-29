// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class XrayConfigLogRedactionTest {
    private val config = """
        {
          "inbounds": [{"tag": "socks", "port": 10808, "settings": {"auth": "password", "accounts": [{"user": "skipi_user", "pass": "skipi_pass"}]}}],
          "outbounds": [
            {"tag": "proxy", "protocol": "vless", "settings": {"vnext": [{"address": "secret.example.test", "port": 443,
              "users": [{"id": "11111111-2222-3333-4444-555555555555", "flow": "xtls-rprx-vision"}]}]},
             "streamSettings": {"security": "reality", "realitySettings": {"serverName": "front.example.test", "publicKey": "PUBKEY", "shortId": "abcd", "fingerprint": "chrome"}}},
            {"tag": "t", "protocol": "trojan", "settings": {"servers": [{"address": "other.example.test", "port": 443, "password": "hunter2"}]}}
          ]
        }
    """.trimIndent()

    @Test
    fun xdriveAccountSecretsAndMasqueCredentialsAreMasked() {
        val redacted = redactXrayConfigForLog(
            """
            {"outbounds": [
              {"tag": "d", "protocol": "vless", "streamSettings": {"network": "xdrive", "xdriveSettings": {
                "service": "google-drive", "secrets": ["drive-client-id", "drive-client-secret", "drive-refresh-token"],
                "template": {"headers": {"Authorization": "Bearer template-token"}},
                "s3": {"endpoint": "https://s3.private.example", "bucket": "private-bucket", "region": "eu"}}}},
              {"tag": "m", "protocol": "masque", "streamSettings": {"network": "masque", "masqueSettings": {
                "user": "masque-user", "pass": "masque-pass", "host": "masque-front.example",
                "headers": {"Authorization": "Bearer masque-header-token", "X-Api-Key": "masque-api-key"},
                "warp": {"privateKey": "WARPPRIV", "publicKey": "WARPPUB", "address": ["172.16.0.2/32"]}}}}
            ]}
            """.trimIndent(),
        )

        listOf(
            "drive-client-id", "drive-client-secret", "drive-refresh-token", "template-token",
            "s3.private.example", "private-bucket", "masque-user", "masque-pass", "masque-front.example",
            "WARPPRIV", "WARPPUB", "172.16.0.2", "masque-header-token", "masque-api-key",
        ).forEach { secret ->
            assertFalse(redacted.contains(secret), "$secret leaked into the log")
        }
        assertTrue(redacted.contains("google-drive"), "the service name is not a secret and helps debugging")
    }

    @Test
    fun naiveOutboundCredentialsAndServerIdentityAreMasked() {
        val redacted = redactXrayConfigForLog(
            """
            {"outbounds": [
              {"tag": "n", "protocol": "naive", "settings": {
                "address": "naive.example.com", "port": 443, "user": "naive-user", "pass": "naive-pass",
                "quic": true, "serverName": "naive-front.example.com", "insecureConcurrency": 4,
                "headers": {"Authorization": "Bearer naive-header-token", "X-Api-Key": "naive-api-key"}}}
            ]}
            """.trimIndent(),
        )

        listOf(
            "naive.example.com", "naive-user", "naive-pass", "naive-front.example.com",
            "naive-header-token", "naive-api-key",
        ).forEach { secret ->
            assertFalse(redacted.contains(secret), "$secret leaked into the log")
        }
        assertTrue(redacted.contains("naive"), "the protocol name is not a secret and helps debugging")
    }

    @Test
    fun credentialsAndServerAddressesAreMasked() {
        val redacted = redactXrayConfigForLog(config)

        listOf(
            "11111111-2222-3333-4444-555555555555",
            "hunter2",
            "skipi_user",
            "skipi_pass",
            "PUBKEY",
            "abcd",
            "secret.example.test",
            "other.example.test",
            "front.example.test",
        ).forEach { secret ->
            assertFalse(redacted.contains(secret), "$secret leaked into the log")
        }
    }

    @Test
    fun structureNeededForDebuggingSurvives() {
        val redacted = redactXrayConfigForLog(config)

        listOf("\"protocol\"", "vless", "trojan", "reality", "10808", "xtls-rprx-vision", "chrome").forEach { kept ->
            assertTrue(redacted.contains(kept), "$kept should still be visible")
        }
    }

    @Test
    fun unparseableInputIsNeverEchoed() {
        val redacted = redactXrayConfigForLog("{not json password=hunter2")

        assertFalse(redacted.contains("hunter2"))
    }

    @Test
    fun transportKeysAndServerIdentifiersAreMasked() {
        val redacted = redactXrayConfigForLog(
            """
            {"outbounds": [
              {"tag": "awg", "protocol": "wireguard", "settings": {"headerProtectionKey": "awg-header-key"}},
              {"tag": "kcp", "protocol": "vless", "streamSettings": {"network": "mkcp", "kcpSettings": {"seed": "kcp-seed-value"}}},
              {"tag": "grpc", "protocol": "vless", "streamSettings": {"network": "grpc",
                "grpcSettings": {"authority": "grpc-front.example.com"},
                "tlsSettings": {"verifyPeerCertByName": "verify-name.example.com"}}},
              {"tag": "x", "protocol": "socks", "settings": {"socksUser": "chain-user", "socksPass": "chain-pass",
                "accessKey": "access-key-value", "accessKeyId": "access-key-id-value", "clientSecret": "client-secret-value",
                "refreshToken": "refresh-token-value", "apiKey": "api-key-value"}}
            ]}
            """.trimIndent(),
        )

        listOf(
            "awg-header-key", "kcp-seed-value", "grpc-front.example.com", "verify-name.example.com", "chain-user",
            "chain-pass", "access-key-value", "access-key-id-value", "client-secret-value", "refresh-token-value",
            "api-key-value",
        ).forEach { secret ->
            assertFalse(redacted.contains(secret), "$secret leaked into the log")
        }
        assertTrue(redacted.contains("mkcp"), "the transport name is not a secret and helps debugging")
    }

    @Test
    fun dnsServerUrlsAreMaskedWhilePlainResolversStayReadable() {
        val redacted = redactXrayConfigForLog(
            """
            {"dns": {"servers": [
              "https://dns.example.com/private-profile-token",
              "https+local://doh.example.net/dns-query/second-token",
              "192.0.2.53",
              "localhost",
              {"address": "https://dns.example.org/third-token", "domains": ["geosite:private"]}
            ]}}
            """.trimIndent(),
        )

        listOf("private-profile-token", "second-token", "third-token", "dns.example.com", "doh.example.net")
            .forEach { secret -> assertFalse(redacted.contains(secret), "$secret leaked into the log") }
        listOf("192.0.2.53", "localhost", "geosite:private").forEach { kept ->
            assertTrue(redacted.contains(kept), "$kept should still be visible")
        }
    }
}

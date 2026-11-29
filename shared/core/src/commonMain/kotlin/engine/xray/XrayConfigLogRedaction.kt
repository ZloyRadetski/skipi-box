// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val Masked = "***"

private val SensitiveKeys = setOf(
    "id", "uuid", "password", "pass", "user", "username", "auth", "token", "secret",
    "privatekey", "publickey", "shortid", "secretkey", "presharedkey", "psk",
    "address", "servername", "sni", "host", "obfspassword", "obfs-password",
    "email", "ip", "hosts",
    // XDRIVE: account secrets, a template that may carry tokens, and the storage endpoint and bucket.
    "secrets", "template", "endpoint", "bucket",
    // MASQUE request headers (Authorization, API keys)
    "headers",
    // AmneziaWG 3 and mKCP keys, and names that identify the server.
    "headerprotectionkey", "seed", "authority", "verifypeercertbyname",
    // Proxy and storage account credentials.
    "socksuser", "sockspass", "accesskey", "accesskeyid", "clientsecret", "refreshtoken", "apikey",
)

private val prettyJson = Json { prettyPrint = true }

/**
 * Renders an Xray config for the app log without credentials or server
 * identity. Logs are kept on the device and shown in the in-app viewer, so the
 * raw config (UUIDs, passwords, hostnames) must never reach them.
 */
fun redactXrayConfigForLog(configJson: String): String {
    val parsed = runCatching { Json.parseToJsonElement(configJson) }.getOrNull()
        ?: return "<config not shown: unparseable>"
    val redacted = parsed.redacted(parentSensitive = false).withDnsServerUrlsMasked()
    return prettyJson.encodeToString(JsonElement.serializer(), redacted)
}

/** A resolver given as a URL in `dns.servers` can carry a private profile token in its host or path. */
private fun JsonElement.withDnsServerUrlsMasked(): JsonElement = mapMember("dns") { dns ->
    dns.mapMember("servers") { servers ->
        if (servers !is JsonArray) return@mapMember servers
        JsonArray(
            servers.map { server ->
                if (server is JsonPrimitive && server.isString && "://" in server.content) JsonPrimitive(Masked) else server
            },
        )
    }
}

/** Applies [transform] to every member called [name], in any spelling, as Xray-core reads keys. */
private fun JsonElement.mapMember(name: String, transform: (JsonElement) -> JsonElement): JsonElement =
    if (this !is JsonObject) {
        this
    } else {
        JsonObject(mapValues { (key, value) -> if (key.equals(name, ignoreCase = true)) transform(value) else value })
    }

private fun JsonElement.redacted(parentSensitive: Boolean): JsonElement = when (this) {
    is JsonObject -> JsonObject(
        mapValues { (key, value) -> value.redacted(parentSensitive = parentSensitive || key.lowercase() in SensitiveKeys) },
    )
    is JsonArray -> JsonArray(map { it.redacted(parentSensitive) })
    is JsonPrimitive -> if (parentSensitive && isString) JsonPrimitive(Masked) else this
}

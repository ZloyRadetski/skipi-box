// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.subscription.StoredSubscription
import features.subscription.SubscriptionMetadata
import features.subscription.SubscriptionProviderLibraries
import features.subscription.SubscriptionProviderLibrary
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Compatibility aliases preserve Desktop call sites and persisted JSON field names. */
typealias DesktopStoredSubscription = StoredSubscription
typealias DesktopSubscriptionLibrary = SubscriptionProviderLibrary

/** Desktop filesystem/JSON adapter; provider operations and validation live in shared core. */
object DesktopSubscriptionLibraries {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun defaultPath(): Path = Path.of(
        System.getenv("APPDATA")?.takeIf(String::isNotBlank) ?: System.getProperty("user.home"),
        "SKIPI", "subscriptions.json",
    )

    fun loadDefault(): Result<DesktopSubscriptionLibrary> = load(defaultPath())
    fun saveDefault(library: DesktopSubscriptionLibrary): Result<Unit> = save(defaultPath(), library)

    fun load(path: Path): Result<DesktopSubscriptionLibrary> = runCatching {
        if (!Files.exists(path)) DesktopSubscriptionLibrary()
        // A blank file is a save cut short, not an empty library: it fails to parse and a copy of it is kept.
        else json.decodeFromString<SubscriptionProviderLibrary>(Files.readString(path, StandardCharsets.UTF_8))
    }

    fun save(path: Path, library: DesktopSubscriptionLibrary): Result<Unit> = runCatching {
        path.parent?.let(Files::createDirectories)
        writeTextAtomically(path, json.encodeToString(library))
    }

    fun addOrReplace(
        library: DesktopSubscriptionLibrary,
        url: String,
        userAgent: String = "",
        name: String = "",
        metadata: SubscriptionMetadata? = null,
    ): DesktopSubscriptionLibrary = SubscriptionProviderLibraries.addOrReplace(
        library = library,
        url = url,
        userAgent = userAgent,
        name = name,
        metadata = metadata,
        nowMillis = System.currentTimeMillis(),
    )

    fun remove(library: DesktopSubscriptionLibrary, subscriptionId: Int): DesktopSubscriptionLibrary =
        SubscriptionProviderLibraries.remove(library, subscriptionId)
}

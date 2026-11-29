// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import android.content.Context
import androidx.core.content.edit
import app.AppState
import app.modes.normalizeLanguageMode
import kotlinx.serialization.json.Json

internal class AppSettingsPreferences(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    /**
     * A stable, app-scoped subscription identifier. The UUID is encrypted with
     * an AES key in AndroidKeyStore; the transmitted value is an HMAC rather
     * than the raw Android ID or local UUID.
     */
    fun getOrCreateSubscriptionHwid(): String {
        synchronized(SubscriptionHwidLock) {
            val installationUuid = resolveInstallationUuid(
                stored = preferences.getString(KeySubscriptionInstallationUuid, null),
                decrypt = ::decryptSubscriptionInstallationUuid,
                persistNew = { generated ->
                    val encrypted = encryptSubscriptionInstallationUuid(generated)
                    check(preferences.edit().putString(KeySubscriptionInstallationUuid, encrypted).commit()) {
                        "Failed to persist subscription installation UUID"
                    }
                },
            )
            return appContext.subscriptionHwid(installationUuid)
        }
    }

    /** Reads only the two keys `attachBaseContext` needs, without decoding the rest of the settings. */
    fun loadLocaleAndColorMode(): LocaleAndColorMode {
        val defaults = AppState()
        return LocaleAndColorMode(
            languageMode = preferences.getInt(KeyLanguageMode, defaults.languageMode).let(::normalizeLanguageMode),
            colorMode = preferences.getInt(KeyColorMode, defaults.colorMode).let(::normalizeStoredColorMode),
        )
    }

    fun load(): AppState = readAppState(preferences)

    /**
     * Writes [state]. With a [previous] state that is already persisted, the large JSON
     * blobs that did not change are not encoded or written again.
     */
    fun save(state: AppState, previous: AppState? = null) {
        if (state == previous) return
        // commit(), not apply(): every caller is on the store's IO save path, and an apply() leaves a pending write that
        // QueuedWork flushes on the main thread when the app is backgrounded.
        preferences.edit(commit = true) {
            // Without a previous state everything is written; otherwise only what differs from the stored values.
            val editor = if (previous == null) this else ChangedValuesEditor(preferences.all, this)
            editor.putAppState(state, previous)
        }
    }

    /** Clears every persisted application preference, including the local HWID seed. */
    fun clear() {
        check(preferences.edit().clear().commit()) {
            "Failed to clear application preferences"
        }
    }
}

internal data class LocaleAndColorMode(val languageMode: Int, val colorMode: Int)

internal val AppUpdateJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

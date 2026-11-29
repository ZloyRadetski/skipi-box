// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import android.annotation.SuppressLint
import android.content.Context
import features.logs.AppLog
import android.os.Build
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import features.subscription.subscriptionHwid as computeSubscriptionHwid
import java.util.UUID
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Returns the stored installation UUID, or creates and persists a new one when there is none.
 * A stored value that cannot be decrypted (for example after the keystore key was lost) is
 * replaced by a new UUID; that is logged once, because the subscription HWID changes with it.
 */
internal fun resolveInstallationUuid(
    stored: String?,
    decrypt: (String) -> String?,
    persistNew: (String) -> Unit,
    generate: () -> String = { UUID.randomUUID().toString() },
): String {
    if (stored != null) {
        decrypt(stored)?.let { return it }
        AppLog.warn(
            "AppSettingsPreferences",
            "Stored subscription installation UUID could not be decrypted; generating a new one",
        )
    }
    return generate().also(persistNew)
}

internal fun encryptSubscriptionInstallationUuid(value: String): String {
    val cipher = Cipher.getInstance(SubscriptionHwidCipherTransformation)
    cipher.init(Cipher.ENCRYPT_MODE, subscriptionHwidEncryptionKey())
    val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
    return listOf(cipher.iv, encrypted)
        .joinToString(SubscriptionHwidEncryptedValueSeparator) { bytes ->
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }
}

internal fun decryptSubscriptionInstallationUuid(value: String): String? {
    val encodedParts = value.split(SubscriptionHwidEncryptedValueSeparator, limit = 2)
    if (encodedParts.size != 2) return null
    return runCatching {
        val initializationVector = Base64.decode(encodedParts[0], Base64.NO_WRAP)
        val encrypted = Base64.decode(encodedParts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(SubscriptionHwidCipherTransformation)
        cipher.init(
            Cipher.DECRYPT_MODE,
            subscriptionHwidEncryptionKey(),
            GCMParameterSpec(SubscriptionHwidGcmTagLengthBits, initializationVector),
        )
        cipher.doFinal(encrypted).toString(StandardCharsets.UTF_8)
    }.getOrNull()?.takeIf(String::isNotBlank)
}

private fun subscriptionHwidEncryptionKey(): SecretKey {
    val keyStore = KeyStore.getInstance(SubscriptionHwidKeyStoreProvider).apply { load(null) }
    if (!keyStore.containsAlias(SubscriptionHwidKeyAlias)) {
        KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            SubscriptionHwidKeyStoreProvider,
        ).apply {
            init(
                KeyGenParameterSpec.Builder(
                    SubscriptionHwidKeyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }
    return keyStore.getKey(SubscriptionHwidKeyAlias, null) as? SecretKey
        ?: error("Subscription identifier key is unavailable")
}

@SuppressLint("HardwareIds")
internal fun Context.subscriptionHwid(localUuid: String): String {
    val androidId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID)
        .orEmpty()
        .ifBlank { packageName }
    return computeSubscriptionHwid(
        listOf(
            androidId,
            Build.MANUFACTURER.orEmpty(),
            Build.MODEL.orEmpty(),
            localUuid,
        ),
    )
}

private const val SubscriptionHwidKeyStoreProvider = "AndroidKeyStore"
private const val SubscriptionHwidKeyAlias = "skipi.subscription.installation.uuid"
private const val SubscriptionHwidCipherTransformation = "AES/GCM/NoPadding"
private const val SubscriptionHwidEncryptedValueSeparator = ":"
private const val SubscriptionHwidGcmTagLengthBits = 128

internal val SubscriptionHwidLock = Any()

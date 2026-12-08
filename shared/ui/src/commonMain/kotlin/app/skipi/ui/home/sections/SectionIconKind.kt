// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home.sections

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** What a section's icon text names; see [features.subscription.SubscriptionSection.icon]. */
internal sealed interface SectionIconKind {
    /** A PNG or WebP picture the provider put in the manifest. */
    class Picture(val bytes: ByteArray) : SectionIconKind

    data class Flag(val countryCode: String) : SectionIconKind

    /** A service logo, by its key in [SectionBrandIcons]. */
    data class Brand(val name: String) : SectionIconKind

    /** One of the app's own symbols, by its name in [SectionIconNames.general]. */
    data class General(val name: String) : SectionIconKind

    data class Emoji(val text: String) : SectionIconKind

    data object Default : SectionIconKind
}

/** The names a manifest and the icon picker may use. */
internal object SectionIconNames {
    val brands: List<String> = listOf(
        "youtube", "telegram", "instagram", "tiktok", "netflix", "spotify", "discord", "whatsapp", "twitch", "steam",
        "roblox", "googlegemini", "openai", "claude", "x", "facebook", "reddit", "github", "google", "apple",
        "playstation", "epicgames", "qbittorrent", "threads", "vk", "notion", "signal", "viber", "zoom",
    )

    val general: List<String> = listOf(
        "servers", "bank", "games", "torrent", "movie", "music", "chat", "shield", "speed", "globe", "star", "home",
        "work", "school", "shopping", "news", "cloud", "lock", "phone", "ai", "video", "block", "bolt", "favorite",
        "folder",
    )

    /** Other words for the same icon. */
    val aliases: Map<String, String> = mapOf(
        "gemini" to "googlegemini",
        "chatgpt" to "openai",
        "twitter" to "x",
        "gov" to "bank",
        "gosuslugi" to "bank",
        "game" to "games",
        "gaming" to "games",
        "p2p" to "torrent",
        "film" to "movie",
        "tv" to "video",
        "noads" to "block",
        "adblock" to "block",
        "world" to "globe",
        "fast" to "speed",
        "server" to "servers",
    )
}

internal fun sectionIconKind(icon: String): SectionIconKind {
    val text = icon.trim()
    if (text.isEmpty()) return SectionIconKind.Default
    if (text.startsWith("data:", ignoreCase = true)) return pictureOf(text) ?: SectionIconKind.Default
    if (text.startsWith("flag:", ignoreCase = true)) {
        val code = text.substring(5).trim().lowercase()
        return if (code.length == 2 && code.all { it in 'a'..'z' }) SectionIconKind.Flag(code) else SectionIconKind.Default
    }
    val word = text.lowercase()
    if (word.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }) {
        val name = SectionIconNames.aliases[word] ?: word
        return when (name) {
            in SectionIconNames.brands -> SectionIconKind.Brand(name)
            in SectionIconNames.general -> SectionIconKind.General(name)
            else -> SectionIconKind.Default
        }
    }
    if (text.contains("://")) return SectionIconKind.Default
    return SectionIconKind.Emoji(text.take(MaxEmojiLength))
}

@OptIn(ExperimentalEncodingApi::class)
private fun pictureOf(dataUri: String): SectionIconKind.Picture? {
    val header = dataUri.substringBefore(',', missingDelimiterValue = "").lowercase()
    if (header !in PictureHeaders) return null
    val bytes = runCatching { Base64.decode(dataUri.substringAfter(',').filterNot(Char::isWhitespace)) }.getOrNull()
    return bytes?.takeIf(ByteArray::isNotEmpty)?.let(SectionIconKind::Picture)
}

private val PictureHeaders = setOf("data:image/png;base64", "data:image/webp;base64")

private const val MaxEmojiLength = 16

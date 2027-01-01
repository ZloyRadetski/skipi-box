// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import features.config.SkipiDeepLink
import features.config.parseSkipiDeepLinkOrNull

/** Ctrl+V, or Command+V on macOS. A text field takes the key first, so the window hears it only outside of one. */
internal fun isPasteShortcut(key: Key, type: KeyEventType, ctrl: Boolean, meta: Boolean, alt: Boolean, shift: Boolean): Boolean =
    type == KeyEventType.KeyDown && key == Key.V && (ctrl || meta) && !alt && !shift

/** What the clipboard text pasted into the window is. */
internal sealed interface DesktopPaste {
    data class Subscription(val install: DesktopSubscriptionInstallUri) : DesktopPaste

    /** A server or a config: the user pasted it, so it needs none of the questions a link from a web page gets. */
    data class ImportLink(val link: SkipiDeepLink) : DesktopPaste

    /** A theme or a command, handled like the same link opened from outside. */
    data class OtherLink(val raw: String) : DesktopPaste

    /** Server links, JSON, YAML and the rest the clipboard import understands or refuses with a reason. */
    data class Text(val text: String) : DesktopPaste
}

internal fun desktopPasteOf(clipboard: String): DesktopPaste? {
    val text = clipboard.trim()
    if (text.isEmpty()) return null
    text.toDesktopSubscriptionInstallClipboardUriOrNull()?.let { return DesktopPaste.Subscription(it) }
    return when (val link = parseSkipiDeepLinkOrNull(text)) {
        null -> DesktopPaste.Text(text)
        is SkipiDeepLink.Subscription, is SkipiDeepLink.ManualServer, is SkipiDeepLink.TrafficConfig -> DesktopPaste.ImportLink(link)
        else -> DesktopPaste.OtherLink(text)
    }
}

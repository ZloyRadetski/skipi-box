// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import kotlin.test.Test
import kotlin.test.assertEquals

/** The public host reader that platforms use for their own confirmation dialogs. */
class SkipiDeepLinkHostTest {
    @Test
    fun readsTheHostThatWillReallyBeContacted() {
        assertEquals("evil.example.com", "https://evil.example.com#@trusted.example.org".hostOrEmpty())
        assertEquals("evil.example.com", "https://evil.example.com?x=@trusted.example.org".hostOrEmpty())
        assertEquals("evil.example.com", "https://user@evil.example.com/sub".hostOrEmpty())
        assertEquals("2001:db8::1", "https://[2001:db8::1]:8443/sub".hostOrEmpty())
        assertEquals("", "no scheme here".hostOrEmpty())
    }
}

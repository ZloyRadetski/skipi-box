// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.focusable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import features.config.SkipiDeepLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DesktopPasteTest {
    private val server = "vless://8b4a2b20-c533-4d13-a3e0-bb0a8d7eb9c6@edge.example:443#Edge"

    @Test
    fun theClipboardTextDecidesWhatIsPasted() {
        assertNull(desktopPasteOf("  \n "))
        assertEquals(
            "https://sub.example.com/abc",
            assertIs<DesktopPaste.Subscription>(desktopPasteOf(" https://sub.example.com/abc\n")).install.url,
        )
        assertEquals(
            "https://sub.example.com/abc",
            assertIs<DesktopPaste.Subscription>(desktopPasteOf("skipi://add/https://sub.example.com/abc")).install.url,
        )
        assertIs<SkipiDeepLink.ManualServer>(assertIs<DesktopPaste.ImportLink>(desktopPasteOf("skipi://add/$server")).link)
        assertEquals(DesktopPaste.OtherLink("skipi://toggle"), desktopPasteOf("skipi://toggle"))
        assertEquals(DesktopPaste.Text(server), desktopPasteOf(server))
    }

    @Test
    fun onlyPlainCtrlOrCommandVIsAPaste() {
        fun paste(key: Key = Key.V, type: KeyEventType = KeyEventType.KeyDown, ctrl: Boolean = false, meta: Boolean = false, alt: Boolean = false, shift: Boolean = false) =
            isPasteShortcut(key, type, ctrl, meta, alt, shift)
        assertTrue(paste(ctrl = true))
        assertTrue(paste(meta = true))
        assertFalse(paste())
        assertFalse(paste(ctrl = true, type = KeyEventType.KeyUp))
        assertFalse(paste(ctrl = true, alt = true))
        assertFalse(paste(ctrl = true, shift = true))
        assertFalse(paste(key = Key.C, ctrl = true))
    }

    /** The window hears the key after its content: a focused text field keeps its own paste. */
    @Test
    fun aTextFieldTakesThePasteBeforeTheWindow() = runComposeUiTest {
        var pastes = 0
        var text by mutableStateOf("")
        setContent {
            Column(
                Modifier.onKeyEvent { event ->
                    isPasteShortcut(event.key, event.type, event.isCtrlPressed, event.isMetaPressed, event.isAltPressed, event.isShiftPressed)
                        .also { if (it) pastes++ }
                },
            ) {
                BasicTextField(text, { text = it }, Modifier.testTag("field"))
                Box(Modifier.size(10.dp).testTag("page").focusable())
            }
        }
        onNodeWithTag("field").requestFocus()
        onNodeWithTag("field").performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.V) } }
        assertEquals(0, pastes)

        onNodeWithTag("page").requestFocus()
        onNodeWithTag("page").performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.V) } }
        assertEquals(1, pastes)
    }
}

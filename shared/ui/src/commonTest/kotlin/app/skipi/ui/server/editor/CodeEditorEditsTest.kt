// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.server.editor

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

class CodeEditorEditsTest {
    private fun field(text: String, start: Int, end: Int = start) = TextFieldValue(text, TextRange(start, end))

    @Test
    fun tabWithACaretMovesToTheNextTabStop() {
        val result = field("ab", 2).withTab(outdent = false)
        assertEquals("ab  ", result.text)
        assertEquals(TextRange(4), result.selection)
    }

    @Test
    fun tabWithASelectionIndentsTheLineInsteadOfReplacingTheSelection() {
        val result = field("hello world", 0, 5).withTab(outdent = false)
        assertEquals("    hello world", result.text)
        assertEquals(TextRange(4, 9), result.selection)
    }

    @Test
    fun tabIndentsEveryLineTheSelectionTouchesAndKeepsTheSelection() {
        val result = field("a\nb\n\nc", 0, 6).withTab(outdent = false)
        assertEquals("    a\n    b\n\n    c", result.text)
        assertEquals(TextRange(4, 6 + 12), result.selection)
    }

    @Test
    fun aSelectionEndingAtTheStartOfALineLeavesThatLineAlone() {
        val result = field("a\nb", 0, 2).withTab(outdent = false)
        assertEquals("    a\nb", result.text)
    }

    @Test
    fun shiftTabTakesOneIndentOffEachLine() {
        val result = field("        a\n  b\nc", 0, 13).withTab(outdent = true)
        assertEquals("    a\nb\nc", result.text)
    }

    @Test
    fun shiftTabRemovesALeadingTabCharacter() {
        assertEquals("a", field("\ta", 2).withTab(outdent = true).text)
    }

    @Test
    fun shiftTabOnAnUnindentedLineChangesNothing() {
        val result = field("abc", 2).withTab(outdent = true)
        assertEquals("abc", result.text)
        assertEquals(TextRange(2), result.selection)
    }

    @Test
    fun enterKeepsTheIndentationOfTheLine() {
        val result = field("  abc", 5).withNewline()
        assertEquals("  abc\n  ", result.text)
        assertEquals(TextRange(8), result.selection)
    }

    @Test
    fun enterAfterAnOpeningBraceAddsALevel() {
        val result = field("{", 1).withNewline()
        assertEquals("{\n    ", result.text)
        assertEquals(TextRange(6), result.selection)
    }

    @Test
    fun enterBetweenBracesPutsTheClosingBraceOnItsOwnLine() {
        val result = field("  {}", 3).withNewline()
        assertEquals("  {\n      \n  }", result.text)
        assertEquals(TextRange(10), result.selection)
    }

    @Test
    fun enterReplacesTheSelection() {
        assertEquals("a\nc", field("abc", 1, 2).withNewline().text)
    }
}

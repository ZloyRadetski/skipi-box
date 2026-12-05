// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.server.editor

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** What one Tab press adds: four columns, written as spaces so the monospace font shows it. */
internal const val CodeEditorIndentWidth = 4

private val IndentUnit = " ".repeat(CodeEditorIndentWidth)

/**
 * Tab and Shift+Tab as a code editor does them.
 *
 * - Tab with a caret moves to the next tab stop; Shift+Tab takes one indent off the caret's line.
 * - With a selection, every line the selection touches is indented or outdented and the selection is kept. A line the
 *   selection only reaches at its very start is left alone.
 * - Empty lines are not indented.
 */
internal fun TextFieldValue.withTab(outdent: Boolean): TextFieldValue {
    val start = selection.min
    val end = selection.max
    if (!outdent && start == end) {
        val column = start - (text.lastIndexOf('\n', start - 1) + 1)
        val pad = " ".repeat(CodeEditorIndentWidth - column % CodeEditorIndentWidth)
        return TextFieldValue(text.substring(0, start) + pad + text.substring(start), TextRange(start + pad.length))
    }

    val firstLineStart = text.lastIndexOf('\n', start - 1) + 1
    // A selection that ends at the start of a line does not include that line.
    val lastChar = if (end > start && text[end - 1] == '\n') end - 1 else end
    val blockEnd = text.indexOf('\n', lastChar).let { if (it < 0) text.length else it }

    var firstDelta = 0
    var totalDelta = 0
    val changed = text.substring(firstLineStart, blockEnd).split('\n').mapIndexed { index, line ->
        val next = if (outdent) line.withoutOneIndent() else if (line.isEmpty()) line else IndentUnit + line
        val delta = next.length - line.length
        if (index == 0) firstDelta = delta
        totalDelta += delta
        next
    }.joinToString("\n")

    val newStart = maxOf(firstLineStart, start + firstDelta)
    val newEnd = if (start == end) newStart else maxOf(newStart, end + totalDelta)
    return TextFieldValue(
        text.substring(0, firstLineStart) + changed + text.substring(blockEnd),
        TextRange(newStart, newEnd),
    )
}

private fun String.withoutOneIndent(): String = when {
    startsWith('\t') -> substring(1)
    else -> substring(minOf(CodeEditorIndentWidth, takeWhile { it == ' ' }.length))
}

/**
 * Enter keeps the indentation of the current line. After an opening brace or bracket it adds one level, and when the
 * matching closing one follows the caret it moves it to a line of its own.
 */
internal fun TextFieldValue.withNewline(): TextFieldValue {
    val start = selection.min
    val end = selection.max
    val lineStart = text.lastIndexOf('\n', start - 1) + 1
    val indent = text.substring(lineStart, start).takeWhile { it == ' ' || it == '\t' }
    val before = text.getOrNull(start - 1)
    val after = text.getOrNull(end)
    val opens = before == '{' || before == '['
    val closesIt = (before == '{' && after == '}') || (before == '[' && after == ']')
    val inserted = StringBuilder("\n").append(indent)
    if (opens) inserted.append(IndentUnit)
    val caret = start + inserted.length
    if (closesIt) inserted.append('\n').append(indent)
    return TextFieldValue(
        text.substring(0, start) + inserted + text.substring(end),
        TextRange(caret),
    )
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.server.editor

import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Raw JSON editor with syntax colors and a line-number gutter. */
@Composable
fun SkipiJsonCodeEditor(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    scrollsInternally: Boolean = true,
) = SkipiCodeEditor(
    label = label,
    value = value,
    onValueChange = onValueChange,
    highlight = { text, colors -> highlightJson(text, colors.syntax, colors.foreground) },
    modifier = modifier,
    readOnly = readOnly,
    scrollsInternally = scrollsInternally,
)

/** Shadowrocket-style profile editor with syntax colors and a line-number gutter. */
@Composable
fun SkipiConfCodeEditor(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    scrollsInternally: Boolean = true,
) = SkipiCodeEditor(
    label = label,
    value = value,
    onValueChange = onValueChange,
    highlight = { text, colors -> highlightConf(text, colors.syntax, colors.foreground, comment = colors.placeholder) },
    modifier = modifier,
    readOnly = readOnly,
    scrollsInternally = scrollsInternally,
)

/**
 * Code editor for hosts without a native one. The text is a plain string owned by the caller;
 * the cursor is kept internally and highlighting is re-applied through a visual transformation.
 */
@Composable
fun SkipiCodeEditor(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    highlight: (text: String, colors: JsonEditorColors) -> AnnotatedString,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    scrollsInternally: Boolean = true,
) {
    val colors = rememberJsonEditorColors()
    // The caret starts at the top: at the end of a long document the first keystroke scrolled the page to the bottom.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange.Zero)) }
    var lastEmitted by remember { mutableStateOf<String?>(null) }
    // An external replacement (for example "Format JSON") moves the cursor to the end.
    // Only a changed [value] is an external replacement. A caller that keeps the text in a plain, non-observable
    // object recomposes this function with its old value after every keystroke; resetting to that would undo typing.
    val seenValue = remember { arrayOf(value) }
    if (value != seenValue[0]) {
        seenValue[0] = value
        if (field.text != value) field = reconcileExternalValue(field, value, lastEmitted)
    }
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TextFieldDefaults.CornerRadius)
    val textStyle = TextStyle(
        color = colors.foreground,
        fontFamily = FontFamily.Monospace,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    val transformation = remember(colors, highlight) {
        // One-entry cache: cursor moves and focus changes re-run the transformation on unchanged text.
        val cache = HighlightCache { highlight(it, colors) }
        VisualTransformation { text ->
            TransformedText(cache.get(text.text), OffsetMapping.Identity)
        }
    }
    val fieldText = field.text
    fun update(updated: TextFieldValue) {
        field = updated
        lastEmitted = updated.text
        if (updated.text != value) onValueChange(updated.text)
    }
    val gutterText = remember(fieldText) { (1..(fieldText.count { it == '\n' } + 1)).joinToString("\n") }

    EditorFrame(focused = focused, colors = colors, shape = shape, modifier = modifier) {
        Row(
            modifier = if (scrollsInternally) {
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            } else {
                // Grows with the document so a surrounding page scrolls instead.
                Modifier.fillMaxWidth().height(IntrinsicSize.Min)
            },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(colors.gutter)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                BasicText(
                    text = gutterText,
                    style = textStyle.copy(color = colors.lineNumber, textAlign = TextAlign.End),
                    modifier = Modifier.widthIn(min = 32.dp),
                )
            }
            Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(colors.separator))
            BasicTextField(
                value = field,
                onValueChange = { updated -> update(updated) },
                readOnly = readOnly,
                textStyle = textStyle,
                cursorBrush = SolidColor(colors.accent),
                visualTransformation = transformation,
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .onPreviewKeyEvent { event ->
                        // Tab indents (a selection is indented, not replaced) and Enter keeps the indentation.
                        if (readOnly || event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) {
                            false
                        } else when (event.key) {
                            Key.Tab -> { update(field.withTab(outdent = event.isShiftPressed)); true }
                            Key.Enter, Key.NumPadEnter -> if (event.isShiftPressed) false else { update(field.withNewline()); true }
                            else -> false
                        }
                    }
                    .onFocusChanged { focused = it.isFocused },
            )
        }
        if (field.text.isEmpty()) {
            BasicText(
                text = label,
                style = MiuixTheme.textStyles.body2.copy(color = colors.placeholder),
                modifier = Modifier.align(Alignment.TopStart).padding(start = 50.dp, top = 9.dp),
            )
        }
    }
}

/** One-entry cache so identical text is not re-highlighted (for example on recomposition without an edit). */
internal class HighlightCache(private val compute: (String) -> AnnotatedString) {
    private var lastText: String? = null
    private var lastResult: AnnotatedString? = null

    fun get(text: String): AnnotatedString {
        val cached = lastResult
        if (cached != null && lastText == text) return cached
        return compute(text).also {
            lastText = text
            lastResult = it
        }
    }
}

/**
 * Applies a new [value] from the caller. A value we emitted ourselves earlier (a stale echo) keeps the
 * cursor and selection, clamped to the new length; anything else is a full external replacement
 * (for example "Format JSON") and moves the cursor to the end.
 */
internal fun reconcileExternalValue(field: TextFieldValue, value: String, lastEmitted: String?): TextFieldValue =
    if (lastEmitted != null && lastEmitted == value) {
        TextFieldValue(
            value,
            TextRange(field.selection.start.coerceIn(0, value.length), field.selection.end.coerceIn(0, value.length)),
        )
    } else {
        TextFieldValue(value, TextRange(value.length))
    }

/**
 * The editor's frame. The focus border animates here, so each animation frame recomposes only this function and not
 * the editor body, whose [content] is skipped while it is unchanged.
 */
@Composable
private fun EditorFrame(
    focused: Boolean,
    colors: JsonEditorColors,
    shape: Shape,
    modifier: Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val borderWidth by animateDpAsState(if (focused) 2.dp else 0.dp)
    val borderColor by animateColorAsState(if (focused) colors.accent else colors.border)
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.background)
            .border(borderWidth, borderColor, shape),
        content = content,
    )
}

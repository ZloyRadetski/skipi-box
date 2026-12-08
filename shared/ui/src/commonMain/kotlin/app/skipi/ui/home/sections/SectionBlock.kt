// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import app.skipi.ui.theme.SkipiTheme

private val BlockRadius = 14.dp
private val BlockInset = 8.dp
private val BlockGap = 6.dp
private val AccentWidth = 3.dp

/**
 * Draws one row's part of its section's block: a tinted card inside the subscription panel with an accent edge on
 * the left, so a section's servers read as one piece that ends at its last server. Rows outside a section are drawn
 * as they are.
 */
@Composable
internal fun SectionBlock(part: SectionBlockPart, content: @Composable BoxScope.() -> Unit) {
    if (part == SectionBlockPart.None) {
        Box(Modifier.fillMaxWidth(), content = content)
        return
    }
    val opens = part == SectionBlockPart.Top || part == SectionBlockPart.Single
    val closes = part == SectionBlockPart.Bottom || part == SectionBlockPart.Single
    val shape = RoundedCornerShape(
        topStart = if (opens) BlockRadius else 0.dp,
        topEnd = if (opens) BlockRadius else 0.dp,
        bottomStart = if (closes) BlockRadius else 0.dp,
        bottomEnd = if (closes) BlockRadius else 0.dp,
    )
    val accent = SkipiTheme.colors.accent
    val tint = accent.copy(alpha = 0.14f)
    val divider = SkipiTheme.colors.onSurface.copy(alpha = 0.08f)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(
                start = BlockInset,
                end = BlockInset,
                top = if (opens) BlockGap else 0.dp,
                bottom = if (closes) BlockGap else 0.dp,
            )
            .clip(shape)
            .background(tint)
            .drawWithContent {
                drawContent()
                drawRect(accent, size = Size(AccentWidth.toPx(), size.height))
                if (!closes) {
                    val width = 0.8.dp.toPx()
                    val y = size.height - width / 2f
                    drawLine(divider, Offset(16.dp.toPx(), y), Offset(size.width - 16.dp.toPx(), y), strokeWidth = width)
                }
            },
        content = content,
    )
}

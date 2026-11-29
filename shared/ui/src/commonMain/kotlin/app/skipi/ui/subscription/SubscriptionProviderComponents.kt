// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.subscription

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import app.skipi.ui.resources.*


@Composable
fun SubscriptionProviderBody(
    color: Color,
    borderColor: Color,
    isLastItem: Boolean,
    bottomCornerRadius: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = if (isLastItem) {
        RoundedCornerShape(
            bottomStart = bottomCornerRadius,
            bottomEnd = bottomCornerRadius,
        )
    } else {
        RectangleShape
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color)
            .drawBehind {
                val stroke = 1.dp.toPx()
                val halfStroke = stroke / 2f
                if (isLastItem && bottomCornerRadius > 0.dp) {
                    val radius = bottomCornerRadius.toPx()
                    val diameter = radius * 2
                    // Left border line
                    drawLine(
                        color = borderColor,
                        start = Offset(halfStroke, 0f),
                        end = Offset(halfStroke, size.height - radius),
                        strokeWidth = stroke,
                    )
                    // Right border line
                    drawLine(
                        color = borderColor,
                        start = Offset(size.width - halfStroke, 0f),
                        end = Offset(size.width - halfStroke, size.height - radius),
                        strokeWidth = stroke,
                    )
                    // Bottom border line
                    drawLine(
                        color = borderColor,
                        start = Offset(radius, size.height - halfStroke),
                        end = Offset(size.width - radius, size.height - halfStroke),
                        strokeWidth = stroke,
                    )
                    // Bottom-left arc
                    drawArc(
                        color = borderColor,
                        startAngle = 90f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(halfStroke, size.height - diameter + halfStroke),
                        size = Size(diameter - stroke, diameter - stroke),
                        style = Stroke(width = stroke),
                    )
                    // Bottom-right arc
                    drawArc(
                        color = borderColor,
                        startAngle = 0f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = Offset(size.width - diameter + halfStroke, size.height - diameter + halfStroke),
                        size = Size(diameter - stroke, diameter - stroke),
                        style = Stroke(width = stroke),
                    )
                } else {
                    // Intermediate item: ONLY left and right borders!
                    drawLine(
                        color = borderColor,
                        start = Offset(halfStroke, 0f),
                        end = Offset(halfStroke, size.height),
                        strokeWidth = stroke,
                    )
                    drawLine(
                        color = borderColor,
                        start = Offset(size.width - halfStroke, 0f),
                        end = Offset(size.width - halfStroke, size.height),
                        strokeWidth = stroke,
                    )
                }
            },
    ) {
        content()
    }
}


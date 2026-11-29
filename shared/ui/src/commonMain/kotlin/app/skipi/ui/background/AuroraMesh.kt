// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.background

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate

private val DarkBlobColors = listOf(
    Color(0xFF4F46E5).copy(alpha = 0.40f),
    Color(0xFF7C3AED).copy(alpha = 0.34f),
    Color(0xFF06B6D4).copy(alpha = 0.30f),
    Color(0xFF10B981).copy(alpha = 0.22f),
)

private val LightBlobColors = listOf(
    Color(0xFF818CF8).copy(alpha = 0.50f),
    Color(0xFFA78BFA).copy(alpha = 0.42f),
    Color(0xFF22D3EE).copy(alpha = 0.38f),
    Color(0xFF34D399).copy(alpha = 0.28f),
)

/**
 * The blob brushes of the mesh, centred on the origin and moved into place, so they are rebuilt only when the size or
 * the theme changes. Used from the draw pass only.
 */
class AuroraDrawCache {
    private var cachedDark = false
    private var cachedRadius = Float.NaN
    private var brushes: List<Brush> = emptyList()

    internal fun brushes(isDark: Boolean, radius: Float): List<Brush> {
        if (isDark != cachedDark || radius != cachedRadius) {
            cachedDark = isDark
            cachedRadius = radius
            brushes = (if (isDark) DarkBlobColors else LightBlobColors).map { color ->
                Brush.radialGradient(
                    colors = listOf(color, Color.Transparent),
                    center = Offset.Zero,
                    radius = radius,
                )
            }
        }
        return brushes
    }
}

fun DrawScope.drawAuroraMesh(
    cache: AuroraDrawCache,
    isDark: Boolean,
    t1: Float,
    t2: Float,
    t3: Float,
    t4: Float,
) {
    val width = size.width
    val height = size.height
    val brushes = cache.brushes(isDark, radius = maxOf(width, height) * 0.65f)

    drawBlob(brushes[0], width * (0.15f + 0.20f * t1), height * (0.10f + 0.16f * (1f - t2)))
    drawBlob(brushes[1], width * (0.85f - 0.22f * t2), height * (0.05f + 0.14f * t3))
    drawBlob(brushes[2], width * (0.25f + 0.25f * (1f - t3)), height * (0.85f - 0.18f * t4))
    drawBlob(brushes[3], width * (0.80f - 0.18f * t4), height * (0.90f - 0.22f * (1f - t1)))
}

/** One blob over the whole canvas, its centre at ([x], [y]). */
private fun DrawScope.drawBlob(brush: Brush, x: Float, y: Float) {
    translate(left = x, top = y) {
        drawRect(brush = brush, topLeft = Offset(-x, -y), size = size)
    }
}

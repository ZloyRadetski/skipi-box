// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.seasonal.SeasonalEvent
import app.skipi.ui.background.LocalSeasonalEvent

/** How far the hat rises above the ring around the button, in button radii. */
private const val HatRise = 0.34f

/** The hat leans towards its pompom. It turns around the centre of the button, so the brim stays on the button's edge. */
private const val HatTiltDegrees = -14f

private const val BrimTufts = 13

private val ClothLight = Color(0xFFE02B43)
private val ClothDark = Color(0xFFB0182F)
private val ClothFold = Color(0xFF96122A)
private val FurShade = Color(0xFFC4C0D2)

/** The room to leave above the ring of a button of [buttonSize] for its hat: none out of the season. */
@Composable
internal fun skipiSantaHatHeadroom(buttonSize: Dp): Dp =
    if (LocalSeasonalEvent.current == SeasonalEvent.NewYear) buttonSize / 2 * HatRise else 0.dp

/**
 * A Santa hat pulled over the top of a round button of [buttonSize], worn for the New Year only. It takes no touches.
 * It rises above the ring around the button by [skipiSantaHatHeadroom].
 */
@Composable
internal fun SkipiSantaHat(buttonSize: Dp, modifier: Modifier = Modifier) {
    if (LocalSeasonalEvent.current != SeasonalEvent.NewYear) return
    Spacer(
        modifier.size(buttonSize).drawWithCache {
            // Everything is measured in button radii from the centre of the button.
            val r = size.minDimension / 2f
            val cloth = hatCloth(r)
            val clothBrush = Brush.horizontalGradient(listOf(ClothLight, ClothDark), startX = -0.6f * r, endX = 0.8f * r)
            val fold = Path().apply {
                moveTo(-0.70f * r, -1.06f * r)
                quadraticTo(-0.52f * r, -1.18f * r, -0.28f * r, -1.16f * r)
            }
            val foldStroke = Stroke(width = 0.03f * r, cap = StrokeCap.Round)
            val brim = hatBrim(r)
            val pompom = Offset(-0.95f * r, -0.92f * r)
            val pompomBrush = Brush.radialGradient(
                0.5f to Color.White,
                1f to FurShade,
                center = pompom - Offset(0.03f * r, 0.04f * r),
                radius = 0.19f * r,
            )
            onDrawBehind {
                translate(left = center.x, top = center.y) {
                    rotate(degrees = HatTiltDegrees, pivot = Offset.Zero) {
                        drawPath(cloth, clothBrush)
                        drawPath(fold, ClothFold, style = foldStroke)
                        // The shade under the fur keeps it visible on a light button.
                        translate(top = 0.03f * r) { drawPath(brim, FurShade) }
                        drawPath(brim, Color.White)
                        drawCircle(pompomBrush, radius = 0.15f * r, center = pompom)
                    }
                }
            }
        },
    )
}

/** The cloth covers the top of the button; its tip folds over to the left and hangs beside it. */
private fun hatCloth(r: Float): Path = Path().apply {
    moveTo(-0.79f * r, -0.62f * r)
    quadraticTo(0f, -0.90f * r, 0.79f * r, -0.62f * r)
    cubicTo(0.80f * r, -1.12f * r, 0.40f * r, -1.43f * r, -0.05f * r, -1.43f * r)
    cubicTo(-0.50f * r, -1.43f * r, -0.88f * r, -1.28f * r, -1.00f * r, -0.95f * r)
    cubicTo(-0.90f * r, -1.02f * r, -0.80f * r, -1.08f * r, -0.70f * r, -1.06f * r)
    quadraticTo(-0.77f * r, -0.85f * r, -0.79f * r, -0.62f * r)
    close()
}

/** The fur brim: overlapping tufts of two sizes on a shallow arc across the button, above the power icon. */
private fun hatBrim(r: Float): Path = Path().apply {
    for (index in 0 until BrimTufts) {
        val across = 2f * index / (BrimTufts - 1) - 1f
        val tuft = Offset(0.80f * across, -0.76f + 0.16f * across * across) * r
        addOval(Rect(center = tuft, radius = (if (index % 2 == 0) 0.135f else 0.12f) * r))
    }
}

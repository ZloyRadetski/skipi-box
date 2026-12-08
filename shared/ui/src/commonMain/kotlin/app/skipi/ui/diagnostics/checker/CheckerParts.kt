// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.diagnostics.checker

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.ui.components.SkipiIcon
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.checker_answered
import app.skipi.ui.resources.checker_connected
import app.skipi.ui.resources.checker_country_cn
import app.skipi.ui.resources.checker_country_ir
import app.skipi.ui.resources.checker_country_ru
import app.skipi.ui.resources.checker_stage_connect
import app.skipi.ui.resources.checker_stage_cutoff
import app.skipi.ui.resources.checker_stage_dns
import app.skipi.ui.resources.checker_stage_http
import app.skipi.ui.resources.checker_stage_timeout
import app.skipi.ui.resources.checker_stage_tls
import app.skipi.ui.resources.checker_status_available
import app.skipi.ui.resources.checker_status_region_locked
import app.skipi.ui.resources.checker_status_unreachable
import app.skipi.ui.settings.readableOn
import app.skipi.ui.theme.SkipiTheme
import features.tools.countryFlagEmoji
import features.tools.reachability.CheckerCountry
import features.tools.reachability.ProbeResult
import features.tools.reachability.ProbeStage
import features.tools.reachability.ServiceStatus
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CheckerCountry.label(): String = stringResource(
    when (this) {
        CheckerCountry.Russia -> Res.string.checker_country_ru
        CheckerCountry.Iran -> Res.string.checker_country_ir
        CheckerCountry.China -> Res.string.checker_country_cn
    },
)

/** The flag of a country from its ISO code, as regional indicator letters. */
internal fun CheckerCountry.flag(): String = countryFlagEmoji(code).orEmpty()

@Composable
internal fun ServiceStatus.color(): Color = when (this) {
    ServiceStatus.Available -> SkipiTheme.colors.success
    ServiceStatus.RegionLocked -> SkipiTheme.colors.warning
    ServiceStatus.Unreachable -> SkipiTheme.colors.error
}

@Composable
internal fun ServiceStatus.label(): String = stringResource(
    when (this) {
        ServiceStatus.Available -> Res.string.checker_status_available
        ServiceStatus.RegionLocked -> Res.string.checker_status_region_locked
        ServiceStatus.Unreachable -> Res.string.checker_status_unreachable
    },
)

/** What a probe saw, in words: the stage it failed at, or the answer. */
@Composable
internal fun ProbeResult.describe(): String = when (this) {
    is ProbeResult.Answered -> stringResource(Res.string.checker_answered, status, millis.toInt())
    is ProbeResult.Connected -> stringResource(Res.string.checker_connected, millis.toInt())
    is ProbeResult.Failed -> stringResource(
        when (stage) {
            ProbeStage.Dns -> Res.string.checker_stage_dns
            ProbeStage.Connect -> Res.string.checker_stage_connect
            ProbeStage.Tls -> Res.string.checker_stage_tls
            ProbeStage.Http -> Res.string.checker_stage_http
            ProbeStage.Cutoff -> Res.string.checker_stage_cutoff
            ProbeStage.Timeout -> Res.string.checker_stage_timeout
        },
    )
}

@Composable
internal fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(10.dp).clip(CircleShape).background(color))
}

@Composable
internal fun CheckerPrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, primary: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = if (primary) ButtonDefaults.buttonColorsPrimary() else ButtonDefaults.buttonColors(),
        modifier = modifier.widthIn(max = 360.dp).fillMaxWidth(),
    ) {
        Text(
            text = text,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (primary) readableOn(MiuixTheme.colorScheme.primary) else MiuixTheme.colorScheme.onSurface,
        )
    }
}

/** A thin bar that fills as [fraction] goes from 0 to 1, in [color] (the accent unless given). */
@Composable
internal fun CheckerProgressBar(fraction: Float, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Box(
        modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(if (color.isSpecified) color else SkipiTheme.colors.accent),
        )
    }
}

/** A heading that opens and closes the section under it. */
@Composable
internal fun CollapsibleHeader(title: String, expanded: Boolean, onToggle: () -> Unit, trailing: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .heightIn(min = 44.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SkipiIcon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            fallbackTint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) Text(trailing, fontSize = 13.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

/**
 * A ring with [icon] in it. [fraction] fills the ring from the top (the progress of a check, or all of it for a
 * verdict); null leaves only the track. It draws only when its values change, so a resting screen asks for no frames.
 */
@Composable
internal fun CheckerStatusRing(icon: ImageVector, accent: Color, fraction: Float?, modifier: Modifier = Modifier) {
    val track = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val shown by animateFloatAsState(fraction?.coerceIn(0f, 1f) ?: 0f, label = "checkerRing")
    Box(modifier.size(76.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(76.dp)) {
            val stroke = 4.dp.toPx()
            val inset = stroke / 2f
            val arc = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
            if (fraction != null && shown > 0f) {
                drawArc(accent, -90f, 360f * shown, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(accent.copy(alpha = if (fraction == null) 0f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            SkipiIcon(
                imageVector = icon,
                contentDescription = null,
                // At rest the icon follows the user's icon colour; a verdict keeps its own.
                tint = if (fraction == null) Color.Unspecified else accent,
                fallbackTint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

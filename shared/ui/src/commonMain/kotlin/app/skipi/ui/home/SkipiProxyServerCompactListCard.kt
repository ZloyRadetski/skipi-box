// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import app.skipi.ui.components.onSecondaryClick
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.stringResource
import app.skipi.ui.resources.home_server_pinned
import app.skipi.ui.resources.Res
import app.skipi.ui.components.SkipiMenuIcons
import app.skipi.ui.components.SkipiIcon
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import app.skipi.ui.theme.SkipiTheme

data class SkipiProxyServerCompactListCardState(
    val flag: String?,
    val title: String,
    val summary: String,
    val protocol: String,
    val protocolColor: Color,
    val transport: String?,
    val transportTextColor: Color,
    val transportContainerColor: Color,
    val selected: Boolean,
    val inSubscriptionGroup: Boolean,
    val latencyText: String?,
    val latencyTesting: Boolean,
    val latencyColor: Color,
    val progressColor: Color,
    val isStrategyGroup: Boolean,
    val isDragging: Boolean,
    /** Null outside selection mode, otherwise whether this row is picked. */
    val marked: Boolean? = null,
    val pinned: Boolean = false,
    /** The row menu is open: the row is highlighted so it is clear whose menu it is. */
    val menuOpen: Boolean = false,
)

data class SkipiProxyServerCompactListCardColors(
    val surface: Color,
    val selectedSurface: Color,
)

internal const val PinnedServerMarkTag = "pinned-server-mark"

/**
 * Shared compact Home server card.
 *
 * [onLongPress] and [overlay] keep platform-specific haptics and action menus
 * at the host boundary while sharing the compact interaction surface itself.
 */
@Composable
fun SkipiProxyServerCompactListCard(
    state: SkipiProxyServerCompactListCardState,
    colors: SkipiProxyServerCompactListCardColors,
    fallbackBadgePainter: Painter? = null,
    titleFontWeight: FontWeight,
    latencyFontWeight: FontWeight,
    onSelect: () -> Unit,
    onLongPress: (Offset) -> Unit,
    overlay: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    dragVisualModifier: Modifier = Modifier,
    dragModifier: Modifier = Modifier,
) {
    val selectedShape = SkipiTheme.shapes.small
    // One row thickness everywhere: manual servers, strategy groups and subscription servers match.
    val compactCardHeight = if (state.isStrategyGroup) 58.dp else 66.dp

    // The gesture detector outlives a recomposition, so it must call the latest callbacks.
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentOnLongPress by rememberUpdatedState(onLongPress)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = compactCardHeight)
            .zIndex(if (state.isDragging) 1f else 0f)
            .then(dragVisualModifier)
            .clip(selectedShape)
            .then(dragModifier),
    ) {
        Card(
            modifier = Modifier
                .matchParentSize()
                .onSecondaryClick { currentOnLongPress(it) }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { currentOnSelect() },
                        onLongPress = { currentOnLongPress(it) },
                    )
                }
                // Screen readers and tests reach the row menu through the standard long-click action.
                .semantics {
                    state.marked?.let { selected = it }
                    onLongClick { currentOnLongPress(Offset.Zero); true }
                },
            colors = CardDefaults.defaultColors(
                color = when {
                    state.marked == true -> state.progressColor.copy(alpha = 0.18f)
                    state.menuOpen -> state.progressColor.copy(alpha = 0.12f)
                    state.selected -> colors.selectedSurface
                    state.inSubscriptionGroup -> Color.Transparent
                    else -> colors.surface
                },
            ),
                insideMargin = PaddingValues(if (state.inSubscriptionGroup) 8.dp else SkipiTheme.spacing.small),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                state.marked?.let { marked ->
                    Checkbox(checked = marked, onCheckedChange = null)
                    Spacer(Modifier.width(SkipiTheme.spacing.small))
                }
                SkipiProxyServerFlagBadge(
                    flag = state.flag,
                    fallbackPainter = fallbackBadgePainter,
                    containerColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                    fallbackTint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.85f),
                    size = if (state.inSubscriptionGroup) 28.dp else 32.dp,
                    shapeRadius = if (state.inSubscriptionGroup) 7.dp else 8.dp,
                )
                Spacer(Modifier.width(SkipiTheme.spacing.small))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = state.title,
                            modifier = Modifier.weight(1f),
                            style = SkipiTheme.typography.titleSmall,
                            fontSize = if (state.inSubscriptionGroup) 14.sp else SkipiTheme.typography.titleSmall.fontSize,
                            fontWeight = titleFontWeight,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // At the end of the title line, so it sits above the ping of the line below.
                        if (state.pinned) {
                            Spacer(Modifier.width(SkipiTheme.spacing.small))
                            SkipiIcon(
                                imageVector = SkipiMenuIcons.Pin,
                                contentDescription = stringResource(Res.string.home_server_pinned),
                                modifier = Modifier.size(14.dp).testTag(PinnedServerMarkTag),
                                fallbackTint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (state.inSubscriptionGroup) 2.dp else SkipiTheme.spacing.extraSmall),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = remember(state.protocol, state.protocolColor, titleFontWeight, state.transport, state.summary) {
                                buildAnnotatedString {
                                    withStyle(SpanStyle(color = state.protocolColor, fontWeight = titleFontWeight)) {
                                        append(state.protocol)
                                    }
                                    state.transport?.takeIf(String::isNotBlank)?.let { append("  ·  $it") }
                                    if (state.summary.isNotBlank()) append("  ·  ${state.summary}")
                                }
                            },
                            modifier = Modifier.weight(1f),
                            style = SkipiTheme.typography.bodySmall,
                            fontSize = if (state.inSubscriptionGroup) 11.sp else SkipiTheme.typography.bodySmall.fontSize,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        when {
                            state.latencyTesting -> {
                                Spacer(Modifier.width(SkipiTheme.spacing.small))
                                InfiniteProgressIndicator(
                                    color = state.progressColor,
                                    size = 12.dp,
                                    strokeWidth = 1.8.dp,
                                )
                            }

                            !state.latencyText.isNullOrBlank() -> {
                                Spacer(Modifier.width(SkipiTheme.spacing.small))
                                Text(
                                    text = state.latencyText,
                                    style = SkipiTheme.typography.labelSmall,
                                    fontSize = if (state.inSubscriptionGroup) 11.sp else SkipiTheme.typography.labelSmall.fontSize,
                                    fontWeight = latencyFontWeight,
                                    color = state.latencyColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        overlay()
    }
}

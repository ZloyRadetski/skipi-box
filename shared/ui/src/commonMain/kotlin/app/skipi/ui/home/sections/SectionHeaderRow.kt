// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home.sections

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.skipi.app.home.ProxyHomeServerSection
import app.skipi.ui.components.SkipiIcon
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.home_section_collapse
import app.skipi.ui.resources.home_section_drag
import app.skipi.ui.resources.home_section_expand
import app.skipi.ui.resources.home_section_has_selected
import app.skipi.ui.theme.SkipiTheme
import org.jetbrains.compose.resources.stringResource

/**
 * The header of one section: its icon and title, how many servers it holds and whether it is open. A closed section
 * that holds the selected server shows a dot. A tap opens or closes it; a long press opens its menu. With a
 * [dragHandle] the header shows a grip that moves the section.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SectionHeaderRow(
    section: ProxyHomeServerSection,
    onToggle: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    dragHandle: Modifier? = null,
) {
    val rotation by animateFloatAsState(if (section.expanded) 180f else 0f, label = "section-chevron")
    val toggleLabel = stringResource(if (section.expanded) Res.string.home_section_collapse else Res.string.home_section_expand)
    val selectedLabel = stringResource(Res.string.home_section_has_selected)
    val showSelectedDot = section.containsSelected && !section.expanded
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .combinedClickable(onClick = onToggle, onLongClick = onLongClick)
            .semantics {
                contentDescription = buildString {
                    append(section.title).append(", ").append(toggleLabel)
                    if (showSelectedDot) append(", ").append(selectedLabel)
                }
            }
            .padding(horizontal = SkipiTheme.spacing.medium, vertical = SkipiTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dragHandle != null) {
            SkipiIcon(
                imageVector = Icons.Rounded.DragIndicator,
                contentDescription = stringResource(Res.string.home_section_drag),
                tint = SkipiTheme.colors.onSurfaceVariant,
                modifier = dragHandle.size(24.dp),
            )
            Spacer(Modifier.width(SkipiTheme.spacing.small))
        }
        SectionIcon(section.icon)
        Spacer(Modifier.width(SkipiTheme.spacing.medium))
        Text(
            text = section.title,
            style = SkipiTheme.typography.titleSmall,
            color = SkipiTheme.colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (showSelectedDot) {
            Box(
                Modifier
                    .padding(start = SkipiTheme.spacing.small)
                    .size(8.dp)
                    .background(SkipiTheme.colors.accent, CircleShape),
            )
        }
        Text(
            text = section.servers.size.toString(),
            style = SkipiTheme.typography.labelMedium,
            color = SkipiTheme.colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = SkipiTheme.spacing.small),
        )
        SkipiIcon(
            imageVector = Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = SkipiTheme.colors.onSurfaceVariant,
            modifier = Modifier.rotate(rotation),
        )
    }
}

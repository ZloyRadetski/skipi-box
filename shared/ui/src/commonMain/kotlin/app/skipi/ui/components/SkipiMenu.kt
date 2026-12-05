// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.skipi.ui.home.MenuLevelWidths
import app.skipi.ui.home.animatedMenuWidth
import app.skipi.ui.home.reportMenuLevelWidth
import app.skipi.ui.theme.SkipiTheme

/** The key of the level that holds the menu's own rows; the levels of submenus are keyed by their door row. */
private const val RootLevelKey = ""

/**
 * The menu of the whole app. It is the app's own popup surface (SkipiMenuPopup), which opens next to
 * the layout it is composed in, so compose it right after the control that opens it, inside a `Box`.
 * [surface], [text], [mutedText] and [outline] recolor the surface and its rows for a screen with its own palette;
 * [header] and [footer] add free content above and below the rows of the top level (a search field, a row of
 * buttons).
 *
 * A row with children opens a submenu in place: the two levels slide past each other while the surface
 * glides to the width of the new one, and the text of a level is laid out once, so it never reflows
 * during the glide. [closeOnSelection] decides whether choosing a row closes the menu.
 */
@Composable
fun SkipiMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    sections: List<SkipiMenuSection>,
    modifier: Modifier = Modifier,
    closeOnSelection: Boolean = closesOnSelection(sections.size),
    accent: Color = SkipiTheme.colors.accent,
    surface: Color = SkipiTheme.colors.surface,
    text: Color = SkipiTheme.colors.onSurface,
    mutedText: Color = SkipiTheme.colors.onSurfaceVariant,
    outline: Color = SkipiTheme.colors.outline,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    alignToAnchorStart: Boolean = false,
) {
    // The path to the open submenu, as the keys of the rows that were opened. Keys, not rows: the rows are
    // rebuilt on every recomposition, and the open level must show their latest state.
    var openedKeys by remember { mutableStateOf(emptyList<String>()) }
    val levelWidths = remember { MenuLevelWidths() }
    val opened = openedKeys.openedRows(sections)
    // A long level is drawn lazily: composing and measuring every row of a list of hundreds opens the menu slowly.
    val lazyRows = remember(sections) { sections.hasLongLevel() }

    SkipiMenuPopup(
        expanded = expanded,
        onDismissRequest = {
            openedKeys = emptyList()
            onDismissRequest()
        },
        modifier = modifier,
        contentModifier = { animatedMenuWidth(levelWidths, openedKeys.lastOrNull() ?: RootLevelKey) },
        lazyRows = lazyRows,
        surface = surface,
        text = text,
        outline = outline,
        alignToAnchorStart = alignToAnchorStart,
    ) {
        AnimatedContent(
            targetState = openedKeys,
            transitionSpec = {
                val direction = if (targetState.size > initialState.size) 1 else -1
                (fadeIn(tween(durationMillis = 180)) + slideInHorizontally(
                    animationSpec = tween(durationMillis = 220),
                    initialOffsetX = { width -> direction * width / 7 },
                )).togetherWith(
                    fadeOut(tween(durationMillis = 120)) + slideOutHorizontally(
                        animationSpec = tween(durationMillis = 180),
                        targetOffsetX = { width -> -direction * width / 7 },
                    ),
                ).using(
                    SizeTransform(clip = false) { _, _ -> tween(durationMillis = 220) },
                )
            },
            label = "skipi_menu_levels",
        ) { levelKeys ->
            // The level on screen while it slides out is the one of its own keys, not of the current ones.
            val rows = levelKeys.openedRows(sections)
            if (lazyRows) {
                val door = rows.lastOrNull()
                LazyMenuLevel(
                    sections = if (door != null) listOf(SkipiMenuSection(door.children)) else sections,
                    backTitle = door?.title,
                    accent = accent,
                    text = text,
                    mutedText = mutedText,
                    outline = outline,
                    header = header.takeIf { door == null },
                    footer = footer.takeIf { door == null },
                    onBack = { openedKeys = openedKeys.dropLast(1) },
                    onItemClick = { item ->
                        if (item.hasChildren) {
                            openedKeys = openedKeys + item.key
                        } else {
                            item.onClick?.invoke()
                            if (closeOnSelection) {
                                openedKeys = emptyList()
                                onDismissRequest()
                            }
                        }
                    },
                )
                return@AnimatedContent
            }
            Column(Modifier.reportMenuLevelWidth(levelWidths, levelKeys.lastOrNull() ?: RootLevelKey)) {
                if (rows.isEmpty()) header?.invoke()
                if (rows.isNotEmpty()) {
                    SkipiMenuRowItem(
                        onClick = { openedKeys = openedKeys.dropLast(1) },
                        text = text,
                        leadingIcon = {
                            SkipiContentIcon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = null,
                                fallbackTint = mutedText,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        label = { SkipiMenuRowLabel(text = rows.last().title, maxLines = 1) },
                    )
                }
                val levelSections = rows.lastOrNull()?.let { door -> listOf(SkipiMenuSection(door.children)) } ?: sections
                levelSections.forEachIndexed { sectionIndex, section ->
                    if (sectionIndex > 0) {
                        Box(
                            Modifier
                                .padding(vertical = 4.dp)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(outline.copy(alpha = 0.2f)),
                        )
                    }
                    section.items.forEach { item ->
                        SkipiMenuRow(
                            item = item,
                            accent = accent,
                            text = text,
                            mutedText = mutedText,
                            onClick = {
                                if (item.hasChildren) {
                                    openedKeys = openedKeys + item.key
                                } else {
                                    item.onClick?.invoke()
                                    if (closeOnSelection) {
                                        openedKeys = emptyList()
                                        onDismissRequest()
                                    }
                                }
                            },
                        )
                    }
                }
                if (rows.isEmpty()) footer?.invoke()
            }
        }
    }
    // Keeps a stale path from outliving the rows it pointed at (the menu was rebuilt without them).
    LaunchedEffect(opened.size, openedKeys.size) {
        if (opened.size != openedKeys.size) openedKeys = openedKeys.take(opened.size)
    }
}

/** One level of a long menu: only the rows on screen are composed and measured. */
@Composable
private fun LazyMenuLevel(
    sections: List<SkipiMenuSection>,
    backTitle: String?,
    accent: Color,
    text: Color,
    mutedText: Color,
    outline: Color,
    header: (@Composable () -> Unit)?,
    footer: (@Composable () -> Unit)?,
    onBack: () -> Unit,
    onItemClick: (SkipiMenuItem) -> Unit,
) {
    LazyColumn(Modifier.fillMaxWidth()) {
        header?.let { item { it() } }
        if (backTitle != null) {
            item {
                SkipiMenuRowItem(
                    onClick = onBack,
                    text = text,
                    leadingIcon = {
                        SkipiContentIcon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = null,
                            fallbackTint = mutedText,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    label = { SkipiMenuRowLabel(text = backTitle, maxLines = 1) },
                )
            }
        }
        sections.forEachIndexed { sectionIndex, section ->
            if (sectionIndex > 0) {
                item {
                    Box(
                        Modifier
                            .padding(vertical = 4.dp)
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(outline.copy(alpha = 0.2f)),
                    )
                }
            }
            itemsIndexed(section.items) { _, menuItem ->
                SkipiMenuRow(
                    item = menuItem,
                    accent = accent,
                    text = text,
                    mutedText = mutedText,
                    onClick = { onItemClick(menuItem) },
                )
            }
        }
        footer?.let { item { it() } }
    }
}

@Composable
private fun SkipiMenuRow(
    item: SkipiMenuItem,
    accent: Color,
    text: Color,
    mutedText: Color,
    onClick: () -> Unit,
) {
    val danger = SkipiTheme.colorScheme.error
    val rowText = if (item.destructive) danger else text
    SkipiMenuRowItem(
        onClick = onClick,
        modifier = if (item.contentDescription == null) {
            Modifier
        } else {
            Modifier.semantics {
                contentDescription = item.contentDescription
                selected = item.selected
            }
        },
        enabled = item.enabled,
        text = rowText,
        leadingIcon = {
            SkipiContentIcon(
                imageVector = item.leadingIcon(),
                contentDescription = null,
                tint = if (item.destructive) danger else Color.Unspecified,
                fallbackTint = if (item.icon == null && item.selected) accent else mutedText,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = when {
            item.hasChildren -> ({
                SkipiContentIcon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    fallbackTint = mutedText,
                    modifier = Modifier.size(18.dp),
                )
            })

            item.hasTrailingCheck() -> ({
                SkipiContentIcon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    fallbackTint = accent,
                    modifier = Modifier.size(18.dp),
                )
            })

            else -> null
        },
        label = {
            Column {
                SkipiMenuRowLabel(text = item.title)
                item.summary?.let { summary ->
                    Text(
                        text = summary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = SkipiTheme.typography.bodySmall,
                        color = mutedText,
                    )
                }
            }
        },
    )
}

/** The rows that were opened along [this] path of keys, outermost first; the path stops at the first key that is gone. */
internal fun List<String>.openedRows(sections: List<SkipiMenuSection>): List<SkipiMenuItem> {
    val rows = ArrayList<SkipiMenuItem>(size)
    var level = sections.flatMap { section -> section.items }
    for (key in this) {
        val door = level.firstOrNull { item -> item.key == key && item.hasChildren } ?: break
        rows += door
        level = door.children
    }
    return rows
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.runtime.Composable
import app.skipi.ui.navigation.SkipiMainDestination
import app.skipi.ui.navigation.SkipiExpressiveNavigationBar
import app.skipi.ui.navigation.SkipiSidebarNavigation
import app.skipi.ui.navigation.SkipiNavigationAction
import app.skipi.ui.navigation.navigationBarSizeForSetting
import app.skipi.ui.navigation.SkipiExpressiveNavigationColors
import app.skipi.ui.theme.SkipiTheme

@Composable
internal fun DesktopBottomNavigation(
    selected: SkipiMainDestination,
    sizeSetting: Int,
    onSelect: (SkipiMainDestination) -> Unit,
) {
    val colors = SkipiTheme.colors
    SkipiExpressiveNavigationBar(
        selectedDestination = selected,
        onSelect = onSelect,
        colors = SkipiExpressiveNavigationColors(
            surface = colors.surface,
            accent = colors.accent,
            onAccent = colors.onAccent,
            onSurfaceVariant = colors.onSurfaceVariant,
            isDark = colors.isDark,
        ),
        size = navigationBarSizeForSetting(sizeSetting),
    )
}

@Composable
internal fun DesktopSidebarNavigation(
    selected: SkipiMainDestination,
    onSelect: (SkipiMainDestination) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    actions: List<SkipiNavigationAction>,
) {
    val colors = SkipiTheme.colors
    SkipiSidebarNavigation(
        showBorder = false,
        selectedDestination = selected,
        onSelect = onSelect,
        actions = actions,
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        colors = SkipiExpressiveNavigationColors(
            surface = colors.surface,
            accent = colors.accent,
            onAccent = colors.onAccent,
            onSurfaceVariant = colors.onSurfaceVariant,
            isDark = colors.isDark,
        ),
    )
}

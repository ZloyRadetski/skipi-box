// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

/** The Desktop theme of a color mode. */
internal fun desktopThemeModeOfColorMode(colorMode: Int): DesktopThemeMode? = when (app.modes.normalizeColorMode(colorMode)) {
    app.modes.ColorModeLight -> DesktopThemeMode.Light
    app.modes.ColorModeDark -> DesktopThemeMode.Dark
    app.modes.ColorModeAmoled -> DesktopThemeMode.Amoled
    app.modes.ColorModeAurora -> DesktopThemeMode.Aurora
    app.modes.ColorModeSakura -> DesktopThemeMode.Sakura
    app.modes.ColorModeForest -> DesktopThemeMode.Forest
    app.modes.ColorModeSunset -> DesktopThemeMode.Sunset
    app.modes.ColorModeSystem -> DesktopThemeMode.System
    else -> null
}

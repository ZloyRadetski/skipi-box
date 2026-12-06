// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import org.jetbrains.skia.Graphics

/** Skia's cache of decoded images and rasterized pictures in the process's own memory (Skia's default: 32 MB). */
internal const val DesktopSkiaResourceCacheBytes = 8 * 1_024 * 1_024

/** Skia's glyph cache (Skia's default: 2 MB). The interface uses a few sizes of one font family. */
internal const val DesktopSkiaFontCacheBytes = 1_024 * 1_024

/** Caps Skia's processor-side caches; the graphics-card one is capped by a property (DesktopGpuResourceCacheLimit). */
internal fun applyDesktopSkiaCacheLimits() {
    Graphics.resourceCacheTotalLimit = DesktopSkiaResourceCacheBytes
    Graphics.fontCacheLimit = DesktopSkiaFontCacheBytes
}

/**
 * What runs once drawing has paused after a burst ([runDesktopNativeMemorySettle]): one collection frees the native
 * memory of dead Skia wrappers, and Skia's processor-side caches are emptied; what the window still shows is drawn
 * again on demand.
 */
internal fun settleDesktopNativeMemory() {
    System.gc()
    runCatching { Graphics.purgeAllCaches() }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import org.jetbrains.skia.Graphics
import kotlin.test.Test
import kotlin.test.assertEquals

// Besides the graphics-card cache, Skia keeps decoded images and rasterized pictures (32 MB by default) and glyphs
// (2 MB) in the process's own memory. One window of this interface needs far less.
class DesktopSkiaCachesTest {
    @Test
    fun theProcessorSideCachesOfSkiaAreCappedAtTheStart() {
        applyDesktopSkiaCacheLimits()

        assertEquals(DesktopSkiaResourceCacheBytes, Graphics.resourceCacheTotalLimit)
        assertEquals(DesktopSkiaFontCacheBytes, Graphics.fontCacheLimit)
        assertEquals(8 * 1_024 * 1_024, DesktopSkiaResourceCacheBytes)
        assertEquals(1_024 * 1_024, DesktopSkiaFontCacheBytes)
    }
}

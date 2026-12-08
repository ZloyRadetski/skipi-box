// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.resources.geo

import kotlin.test.Test
import kotlin.test.assertEquals

class GeoInstallBannerTest {
    @Test
    fun smallCountsAreShownInKilobytesAndLargeOnesInMegabytesWithOneDecimal() {
        assertEquals("0 KB", formatGeoBytes(0))
        assertEquals("1 KB", formatGeoBytes(1))
        assertEquals("1024 KB", formatGeoBytes(1024 * 1024 - 1))
        assertEquals("1.0 MB", formatGeoBytes(1024 * 1024))
        assertEquals("70.3 MB", formatGeoBytes(73_745_000))
    }
}

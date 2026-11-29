// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import kotlin.test.Test
import kotlin.test.assertEquals

class SaturatingByteSumTest {
    @Test
    fun theSumNeitherOverflowsNorTurnsNegative() {
        assertEquals(Long.MAX_VALUE, saturatingByteSum(Long.MAX_VALUE - 5, 10))
        assertEquals(42L, saturatingByteSum(-10, 42))
        assertEquals(30L, saturatingByteSum(10, 20))
    }
}

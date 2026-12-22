// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopLastGroupStoreTest {
    @Test
    fun theLastGroupSurvivesARestart() {
        val dir = Files.createTempDirectory("group").resolve("not-created-yet")
        assertNull(DesktopLastGroupStore(dir).load())
        DesktopLastGroupStore(dir).save("subscription:first")
        DesktopLastGroupStore(dir).save("subscription:fifth")
        assertEquals("subscription:fifth", DesktopLastGroupStore(dir).load())
    }
}

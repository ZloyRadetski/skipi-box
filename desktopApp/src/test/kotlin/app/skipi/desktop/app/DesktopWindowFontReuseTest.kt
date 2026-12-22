// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop.app

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import app.skipi.desktop.DesktopAppTheme
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertSame

/** The main window is made anew when it comes back from the tray, and the tray menu is a window too. */
class DesktopWindowFontReuseTest {
    @Test
    fun everyWindowUsesTheSameLoadedFonts() {
        val first = assertNotNull(resolverOfANewWindow())
        assertSame(first, resolverOfANewWindow())
    }

    private fun resolverOfANewWindow(): FontFamily.Resolver? {
        var used: FontFamily.Resolver? = null
        val scene = ImageComposeScene(width = 64, height = 64) {
            DesktopAppTheme {
                val resolver = LocalFontFamilyResolver.current
                SideEffect { used = resolver }
            }
        }
        scene.render()
        scene.close()
        return used
    }
}

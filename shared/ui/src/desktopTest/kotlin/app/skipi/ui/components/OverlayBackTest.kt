// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import app.skipi.ui.server.editor.SkipiProxyServerQrCodeDialog
import app.skipi.ui.settings.CustomThemeLinkDialog
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import app.skipi.ui.updater.SkipiAppUpdateChangelogDialog
import features.config.CustomThemeShare
import features.updater.AppUpdateInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The host's Back (Escape, the mouse's back button) closes the overlay on top, not the screen under it. */
@OptIn(ExperimentalTestApi::class)
class OverlayBackTest {
    private val backs = BackActions()
    private var screenBacks = 0
    private var dismissals = 0

    private fun ComposeUiTest.showOverScreen(overlay: @Composable () -> Unit) {
        backs.push { screenBacks++ }
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                CompositionLocalProvider(LocalBackActions provides backs) {
                    Box { overlay() }
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.assertBackDismissesTheOverlay() {
        runOnIdle { assertTrue(backs.invokeNewest()) }
        waitForIdle()
        assertEquals(1, dismissals, "Back must dismiss the overlay")
        assertEquals(0, screenBacks, "Back must not reach the screen under the overlay")
    }

    @Test
    fun backDismissesTheColorPickerDialog() = runComposeUiTest {
        showOverScreen {
            ColorPickerDialog(
                show = true,
                title = "Accent",
                initialColor = Color.Red,
                onDismissRequest = { dismissals++ },
                onColorSelected = {},
            )
        }
        assertBackDismissesTheOverlay()
    }

    @Test
    fun backDismissesAThemeDialog() = runComposeUiTest {
        showOverScreen {
            CustomThemeLinkDialog(
                theme = CustomThemeShare(
                    name = "Example",
                    dark = true,
                    accent = 0xFF3B82F6,
                    background = 0xFF000000,
                    surface = 0xFF111111,
                    surfaceVariant = 0xFF222222,
                    text = 0xFFFFFFFF,
                    textSecondary = 0xFFAAAAAA,
                ),
                library = emptyList(),
                onAdd = {},
                onDismiss = { dismissals++ },
            )
        }
        assertBackDismissesTheOverlay()
    }

    @Test
    fun backDismissesTheUpdateChangelogDialog() = runComposeUiTest {
        showOverScreen {
            SkipiAppUpdateChangelogDialog(
                show = true,
                updateInfo = AppUpdateInfo(
                    versionName = "9.9.9",
                    versionCode = 999,
                    releaseTitle = "Example release",
                    changelog = "Example change",
                    downloadUrl = "https://example.com/app.apk",
                    assetName = "app.apk",
                    apkSizeBytes = 1_048_576,
                    publishedAt = "2026-01-01T00:00:00Z",
                ),
                onDismiss = { dismissals++ },
                onInstallClick = {},
            )
        }
        assertBackDismissesTheOverlay()
    }

    @Test
    fun backDismissesTheQrCodeDialog() = runComposeUiTest {
        showOverScreen {
            SkipiProxyServerQrCodeDialog(
                title = "Example server",
                qrCode = null,
                generationFailedMessage = "No code",
                onDismissRequest = { dismissals++ },
            )
        }
        assertBackDismissesTheOverlay()
    }

    @Test
    fun backDismissesAnOpenMenu() = runComposeUiTest {
        showOverScreen {
            SkipiMenuPopup(expanded = true, onDismissRequest = { dismissals++ }) {}
        }
        assertBackDismissesTheOverlay()
    }

    @Test
    fun backReachesTheScreenAgainOnceAMenuIsClosed() = runComposeUiTest {
        var expanded by mutableStateOf(true)
        showOverScreen {
            SkipiMenuPopup(expanded = expanded, onDismissRequest = { dismissals++ }) {}
        }

        expanded = false
        waitForIdle()
        runOnIdle { assertTrue(backs.invokeNewest()) }

        assertEquals(1, screenBacks)
        assertEquals(0, dismissals)
    }
}

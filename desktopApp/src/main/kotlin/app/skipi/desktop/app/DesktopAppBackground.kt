// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import app.skipi.ui.anim.LocalDecorativeMotion
import app.skipi.ui.background.CalendarDay
import app.skipi.ui.background.SkipiAppBackground
import app.skipi.ui.background.SkipiSeasonalDecoration
import app.skipi.ui.background.rememberSeasonalEvent
import app.skipi.ui.settings.AppearanceSettingValues
import app.skipi.ui.theme.SkipiTheme
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Desktop host of the shared page background, driven by the persisted appearance settings. [decorativeMotion] is
 * false while the window is out of use: decorations in it and in [content] then hold still and ask for no frames.
 * [reduceMotion] follows the system's animation setting: no snow, no breathing.
 */
@Composable
internal fun DesktopAppBackground(
    settings: DesktopAppSettings,
    isConnected: Boolean,
    decorativeMotion: Boolean,
    reduceMotion: Boolean,
    content: @Composable () -> Unit,
) {
    val style = settings.backgroundStyle ?: AppearanceSettingValues.BackgroundStyleClassic
    val version = DesktopBackgroundPhoto.version
    val photo: ImageBitmap? = if (style == AppearanceSettingValues.BackgroundStylePhoto) {
        produceState<ImageBitmap?>(null, version) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val file = DesktopBackgroundPhoto.store.file().toFile()
                    if (file.exists()) ImageIO.read(file)?.toComposeImageBitmap() else null
                }.getOrNull()
            }
        }.value
    } else {
        null
    }
    val seasonalEvent = rememberSeasonalEvent(settings.enableSeasonalEvents) {
        val today = java.time.LocalDate.now()
        CalendarDay(today.monthValue, today.dayOfMonth)
    }
    CompositionLocalProvider(LocalDecorativeMotion provides decorativeMotion) {
    SkipiSeasonalDecoration(seasonalEvent, reduceMotion = reduceMotion) {
        SkipiAppBackground(
            style = style,
            isDark = SkipiTheme.colors.isDark,
            solidColor = SkipiTheme.colors.background,
            isConnected = isConnected,
            dimPercent = settings.backgroundPhotoDimPercent ?: 45,
            photo = photo,
            blurPercent = settings.backgroundPhotoBlurPercent ?: 0,
            reduceMotion = reduceMotion,
            content = content,
        )
    }
    }
}

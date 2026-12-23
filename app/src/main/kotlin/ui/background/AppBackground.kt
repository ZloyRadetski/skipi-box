// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package ui.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import app.LocalAppStateStore
import app.collectAppState
import app.modes.BackgroundStyleAurora
import app.modes.BackgroundStyleClassic
import app.modes.BackgroundStyleConnection
import app.modes.BackgroundStylePhoto
import app.skipi.ui.background.CalendarDay
import app.skipi.ui.background.SkipiAppBackground
import app.skipi.ui.background.SkipiSeasonalDecoration
import app.skipi.ui.background.rememberSeasonalEvent
import app.skipi.ui.anim.rememberInfinitePulse
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.SoftReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ui.AppTheme

import android.graphics.Matrix
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.os.Build
import android.os.PowerManager
import utils.runCatchingCancellable

private const val BackgroundPhotoFileName = "custom_background.jpg"
private const val MaxPhotoDimension = 2560

var backgroundPhotoUpdateSeed by mutableLongStateOf(0L)
    private set

fun customBackgroundPhotoFile(context: Context): File =
    File(context.filesDir, BackgroundPhotoFileName)

fun customBackgroundPhotoExists(context: Context): Boolean =
    customBackgroundPhotoFile(context).exists()

/** Width of the copy of a [width]x[height] photo that just covers the area; never above the photo's own. */
private fun coveringWidth(width: Int, height: Int, areaWidth: Int, areaHeight: Int): Int {
    val widthDecides = areaWidth.toLong() * height >= areaHeight.toLong() * width
    val covering = if (widthDecides) areaWidth.toLong() else (areaHeight.toLong() * width + height - 1) / height
    return covering.coerceIn(1L, width.toLong()).toInt()
}

/** Largest power of two that keeps both sides at least as big as asked. */
private fun sampleSizeFor(width: Int, height: Int, minWidth: Int, minHeight: Int): Int {
    var sampleSize = 1
    while (width / (sampleSize * 2) >= minWidth && height / (sampleSize * 2) >= minHeight) {
        sampleSize *= 2
    }
    return sampleSize
}

/**
 * The fallback blur radius counts bitmap pixels and was tuned on a photo sampled only above [MaxPhotoDimension]:
 * [blurRadiusScale] is how much smaller than that copy this one is, so the blur looks the same.
 */
private class DecodedPhoto(
    val bitmap: ImageBitmap,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val blurRadiusScale: Float,
)

private data class DecodedPhotoKey(val path: String, val modifiedAt: Long, val length: Long, val seed: Long)

/** Pages that draw the bitmap keep it alive; once none does, memory pressure may take it. */
private class CachedBitmap<K>(val key: K, bitmap: ImageBitmap) {
    val bitmap = SoftReference(bitmap)
}

private class CachedPhoto(val key: DecodedPhotoKey, photo: DecodedPhoto) {
    val sourceWidth = photo.sourceWidth
    val sourceHeight = photo.sourceHeight
    val blurRadiusScale = photo.blurRadiusScale
    val bitmap = SoftReference(photo.bitmap)
}

private val photoCacheLock = Any()
private var decodedPhoto: CachedPhoto? = null
private var blurredPhoto: CachedBitmap<Pair<ImageBitmap, Float>>? = null

/**
 * The saved photo, scaled to cover the area it is drawn in, decoded once and shared by every page until the file
 * changes or a larger area asks for more pixels. Call it off the main thread.
 */
fun loadCustomBackgroundBitmap(
    context: Context,
    areaWidth: Int = context.resources.displayMetrics.widthPixels,
    areaHeight: Int = context.resources.displayMetrics.heightPixels,
): ImageBitmap? = loadBackgroundPhoto(context, areaWidth, areaHeight)?.bitmap

private fun loadBackgroundPhoto(context: Context, areaWidth: Int, areaHeight: Int): DecodedPhoto? =
    synchronized(photoCacheLock) {
        val file = customBackgroundPhotoFile(context)
        if (!file.exists() || file.length() == 0L) {
            forgetCachedPhoto()
            return@synchronized null
        }
        val key = DecodedPhotoKey(file.absolutePath, file.lastModified(), file.length(), backgroundPhotoUpdateSeed)
        decodedPhoto?.takeIf { it.key == key }?.let { cached ->
            val bitmap = cached.bitmap.get()
            val neededWidth = coveringWidth(cached.sourceWidth, cached.sourceHeight, areaWidth, areaHeight)
            if (bitmap != null && bitmap.width >= neededWidth) {
                return@synchronized DecodedPhoto(bitmap, cached.sourceWidth, cached.sourceHeight, cached.blurRadiusScale)
            }
        }
        decodeCustomBackgroundBitmap(context, file, areaWidth, areaHeight)?.also { decodedPhoto = CachedPhoto(key, it) }
    }

/** The blurred copy for devices without `Modifier.blur`, computed once per photo and radius. */
private fun cachedBlurredPhoto(photo: ImageBitmap, radiusPx: Float): ImageBitmap = synchronized(photoCacheLock) {
    val key = photo to radiusPx
    blurredPhoto?.takeIf { it.key == key }?.bitmap?.get()
        ?: blurredImageBitmap(photo.asAndroidBitmap(), radiusPx).also { blurredPhoto = CachedBitmap(key, it) }
}

private fun forgetCachedPhoto() {
    synchronized(photoCacheLock) {
        decodedPhoto = null
        blurredPhoto = null
    }
}

private fun decodeCustomBackgroundBitmap(context: Context, file: File, areaWidth: Int, areaHeight: Int): DecodedPhoto? {
    return runCatching {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
        val width = boundsOptions.outWidth
        val height = boundsOptions.outHeight
        if (width <= 0 || height <= 0) return null

        val targetWidth = coveringWidth(width, height, areaWidth, areaHeight)
        val targetHeight = ((height.toLong() * targetWidth + width - 1) / width).toInt()
        val sampleSize = sampleSizeFor(width, height, targetWidth, targetHeight)
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            // Sampling only halves; the density ratio scales the rest of the way to the target.
            if (width / sampleSize > targetWidth) {
                inScaled = true
                inDensity = width / sampleSize
                inTargetDensity = targetWidth
            }
        }
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOptions) ?: return null

        val displayMetrics = context.resources.displayMetrics
        val maxTarget = maxOf(displayMetrics.widthPixels, displayMetrics.heightPixels, MaxPhotoDimension)
        val tunedWidth = width / sampleSizeFor(width, height, maxTarget, maxTarget)
        DecodedPhoto(bitmap.asImageBitmap(), width, height, bitmap.width.toFloat() / tunedWidth)
    }.getOrNull()
}

suspend fun saveCustomBackgroundPhoto(context: Context, uri: Uri): Boolean =
    withContext(Dispatchers.IO) {
        runCatchingCancellable {
            val bitmap = decodeBitmapFromUri(context, uri) ?: return@runCatchingCancellable false
            val targetFile = customBackgroundPhotoFile(context)
            val tempFile = File(context.filesDir, "custom_background_tmp.jpg")
            FileOutputStream(tempFile).use { output ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)
            }
            bitmap.recycle()
            if (tempFile.exists() && tempFile.length() > 0) {
                if (targetFile.exists()) targetFile.delete()
                tempFile.renameTo(targetFile)
            }
            withContext(Dispatchers.Main.immediate) {
                backgroundPhotoUpdateSeed = System.currentTimeMillis()
            }
            true
        }.getOrDefault(false)
    }

private fun decodeBitmapFromUri(context: Context, uri: Uri): Bitmap? =
    decodeBitmapWithImageDecoder(context, uri) ?: decodeBitmapWithBitmapFactory(context, uri)

/** ImageDecoder reads more formats and applies the orientation itself; it can still refuse a file. */
private fun decodeBitmapWithImageDecoder(context: Context, uri: Uri): Bitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
    return runCatching {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            var sampleSize = 1
            while (width / (sampleSize * 2) >= MaxPhotoDimension || height / (sampleSize * 2) >= MaxPhotoDimension) {
                sampleSize *= 2
            }
            if (sampleSize > 1) {
                decoder.setTargetSampleSize(sampleSize)
            }
        }
    }.getOrNull()
}

private fun decodeBitmapWithBitmapFactory(context: Context, uri: Uri): Bitmap? {
    return runCatching {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }
        val width = boundsOptions.outWidth
        val height = boundsOptions.outHeight
        if (width <= 0 || height <= 0) return null

        var sampleSize = 1
        while (width / (sampleSize * 2) >= MaxPhotoDimension || height / (sampleSize * 2) >= MaxPhotoDimension) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return null

        val rotationDegrees = getExifRotation(context, uri)
        if (rotationDegrees != 0) {
            val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated != decoded) {
                decoded.recycle()
            }
            rotated
        } else {
            decoded
        }
    }.getOrNull()
}

private fun getExifRotation(context: Context, uri: Uri): Int {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } ?: 0
    }.getOrDefault(0)
}

fun clearCustomBackgroundPhoto(context: Context): Boolean {
    val file = customBackgroundPhotoFile(context)
    val deleted = if (file.exists()) file.delete() else true
    forgetCachedPhoto()
    backgroundPhotoUpdateSeed = System.currentTimeMillis()
    return deleted
}

/** Reports whether power saving is on, now and after every switch, until the returned handle is closed. */
internal fun listenForPowerSaveMode(context: Context, onChange: (Boolean) -> Unit): AutoCloseable {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = onChange(powerManager?.isPowerSaveMode == true)
    }
    ContextCompat.registerReceiver(
        context,
        receiver,
        IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
        ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    onChange(powerManager?.isPowerSaveMode == true)
    return AutoCloseable { context.unregisterReceiver(receiver) }
}

@Composable
private fun rememberPowerSaveMode(context: Context): Boolean {
    val enabled by produceState(initialValue = false, context) {
        val listener = listenForPowerSaveMode(context) { value = it }
        awaitDispose { listener.close() }
    }
    return enabled
}

private data class BackgroundSettings(
    val style: Int,
    val dimPercent: Int,
    val blurPercent: Int,
    val connected: Boolean,
)

@Composable
fun AppBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val stateStore = LocalAppStateStore.current
    val appState = stateStore.collectAppState()
    // Only these three fields matter here; unrelated state changes must not rebuild the background.
    val settings by remember {
        derivedStateOf {
            val state = appState.value
            BackgroundSettings(state.backgroundStyle, state.backgroundPhotoDimPercent, state.backgroundPhotoBlurPercent, state.proxyRunning)
        }
    }
    val context = LocalContext.current
    val photoSeed = backgroundPhotoUpdateSeed
    val isPhotoStyle = settings.style == BackgroundStylePhoto
    // Decoded off the main thread; the previous bitmap stays on screen until the new one is ready.
    // Modifier.blur works from API 31; older devices get a blurred copy of the bitmap, cached per (photo, percent).
    val nativeBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val fallbackBlurPercent = if (nativeBlur) 0 else settings.blurPercent
    val density = LocalDensity.current.density
    // The photo is decoded for the area it covers, known after the first measure.
    var area by remember { mutableStateOf(IntSize.Zero) }
    val photoState = produceState<ImageBitmap?>(initialValue = null, photoSeed, isPhotoStyle, fallbackBlurPercent, area) {
        if (!isPhotoStyle) {
            value = null
        } else if (area != IntSize.Zero) {
            value = withContext(Dispatchers.IO) {
                val decoded = loadBackgroundPhoto(context, area.width, area.height)
                if (decoded == null || fallbackBlurPercent <= 0) {
                    decoded?.bitmap
                } else {
                    runCatchingCancellable {
                        val radiusDp = app.skipi.ui.background.backgroundBlurRadiusDp(fallbackBlurPercent)
                        cachedBlurredPhoto(decoded.bitmap, radiusDp * density * decoded.blurRadiusScale)
                    }.getOrDefault(decoded.bitmap)
                }
            }
        }
    }
    val photo: ImageBitmap? = if (isPhotoStyle) photoState.value else null
    val powerSaveMode = rememberPowerSaveMode(context)

    SkipiAppBackground(
        style = settings.style,
        isDark = AppTheme.colors.isDark,
        solidColor = AppTheme.colors.background,
        isConnected = settings.connected,
        dimPercent = settings.dimPercent,
        blurPercent = if (nativeBlur) settings.blurPercent else 0,
        photo = photo,
        reduceMotion = powerSaveMode,
        modifier = modifier.onSizeChanged { area = it },
        content = content,
    )
}

/** The holiday decoration of the whole window; the pages inside draw only their own backgrounds. */
@Composable
fun AppSeasonalDecoration(content: @Composable () -> Unit) {
    val appState = LocalAppStateStore.current.collectAppState()
    val enabled by remember { derivedStateOf { appState.value.enableSeasonalEvents } }
    val seasonalEvent = rememberSeasonalEvent(enabled) {
        // java.time needs API 26; the app supports 24.
        val today = java.util.Calendar.getInstance()
        // Calendar.MONTH counts from 0.
        CalendarDay(today.get(java.util.Calendar.MONTH) + 1, today.get(java.util.Calendar.DAY_OF_MONTH))
    }
    SkipiSeasonalDecoration(
        event = seasonalEvent,
        reduceMotion = rememberPowerSaveMode(LocalContext.current),
        content = content,
    )
}

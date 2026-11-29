// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package ui.background

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every page draws the background, so the saved photo is decoded once and shared. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CustomBackgroundBitmapCacheTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @After
    fun cleanup() {
        clearCustomBackgroundPhoto(context)
    }

    @Test
    fun anUnchangedPhotoIsDecodedOnce() {
        writePhoto(width = 40, height = 20)

        val first = loadCustomBackgroundBitmap(context)

        assertNotNull(first)
        assertSame(first, loadCustomBackgroundBitmap(context))
    }

    @Test
    fun aRemovedOrReplacedPhotoIsNotServedFromTheCache() {
        writePhoto(width = 40, height = 20)
        loadCustomBackgroundBitmap(context)

        clearCustomBackgroundPhoto(context)
        assertNull(loadCustomBackgroundBitmap(context))

        writePhoto(width = 60, height = 30)
        assertEquals(60, loadCustomBackgroundBitmap(context)?.width)
    }

    private fun writePhoto(width: Int, height: Int) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        customBackgroundPhotoFile(context).outputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)
        }
    }
}

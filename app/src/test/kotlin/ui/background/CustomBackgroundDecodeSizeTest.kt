// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package ui.background

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A camera photo at full size takes tens of megabytes; the screen needs only what covers it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class CustomBackgroundDecodeSizeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun writePhoto() {
        val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        customBackgroundPhotoFile(context).outputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)
        }
    }

    @After
    fun cleanup() {
        clearCustomBackgroundPhoto(context)
    }

    @Test
    fun thePhotoIsDecodedToJustCoverTheArea() {
        val tall = loadCustomBackgroundBitmap(context, areaWidth = 40, areaHeight = 90)!!

        assertEquals(120 to 90, tall.width to tall.height)
    }

    @Test
    fun thePhotoIsNeverUpscaled() {
        val photo = loadCustomBackgroundBitmap(context, areaWidth = 1000, areaHeight = 1000)!!

        assertEquals(400 to 300, photo.width to photo.height)
    }

    @Test
    fun onlyALargerAreaDecodesAgain() {
        val first = loadCustomBackgroundBitmap(context, areaWidth = 100, areaHeight = 150)

        assertSame(first, loadCustomBackgroundBitmap(context, areaWidth = 150, areaHeight = 100))

        val larger = loadCustomBackgroundBitmap(context, areaWidth = 200, areaHeight = 225)!!
        assertNotSame(first, larger)
        assertEquals(300 to 225, larger.width to larger.height)
        assertSame(larger, loadCustomBackgroundBitmap(context, areaWidth = 100, areaHeight = 150))
    }
}

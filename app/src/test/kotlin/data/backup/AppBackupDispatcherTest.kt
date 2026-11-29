// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data.backup

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.AppState
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** A backup can be large, so its JSON is built and parsed away from the caller's (main) thread. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppBackupDispatcherTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val uri = Uri.parse("content://example.com/backup.json")

    @Test
    fun encodingAndDecodingRunOnTheSerializationDispatcher() = runBlocking {
        val dispatcher = CountingDispatcher()
        val written = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(uri, written)
        val useCase = AppBackupUseCase(
            context = context,
            filePicker = { uri },
            fileCreator = { uri },
            serializationDispatcher = dispatcher,
        )

        assertTrue(useCase.export(AppState()))
        val afterExport = dispatcher.dispatches.get()
        assertTrue("export encodes on the dispatcher", afterExport > 0)

        shadowOf(context.contentResolver)
            .registerInputStream(uri, ByteArrayInputStream(written.toByteArray()))
        useCase.readRestorePreview()
        assertTrue("restore decodes on the dispatcher", dispatcher.dispatches.get() > afterExport)
    }

    private class CountingDispatcher : CoroutineDispatcher() {
        val dispatches = AtomicInteger()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            dispatches.incrementAndGet()
            Dispatchers.Default.dispatch(context, block)
        }
    }
}

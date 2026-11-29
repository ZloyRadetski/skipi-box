// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.updater.runtime

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Data
import androidx.work.ForegroundUpdater
import androidx.work.ListenableWorker
import androidx.work.ProgressUpdater
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.impl.utils.taskexecutor.TaskExecutor
import features.updater.AppUpdateChannel
import java.lang.reflect.Proxy
import java.util.UUID
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * WorkManager can start work an earlier build left queued before the application has cancelled it, so a build
 * without self-update must have workers that do nothing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SelfUpdateDisabledWorkersTest {
    // A plain Application: a disabled worker must finish before it reaches for any application state.
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun theReleaseCheckWorkerDoesNothing() = runBlocking {
        val worker = AppUpdateWorker(context, workerParameters(), selfUpdateEnabled = false)

        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertTrue("no check may be recorded", AppUpdateCheckStore(context, AppUpdateChannel.Stable).isDue())
    }

    @Test
    fun theDownloadWorkerDoesNothing() = runBlocking {
        val worker = AppUpdateDownloadWorker(context, workerParameters(), selfUpdateEnabled = false)

        assertEquals(ListenableWorker.Result.success(), worker.doWork())
    }

    private fun workerParameters() = WorkerParameters(
        UUID.randomUUID(),
        Data.EMPTY,
        emptyList<String>(),
        WorkerParameters.RuntimeExtras(),
        0,
        0,
        Executor { it.run() },
        Dispatchers.Default,
        unused(TaskExecutor::class.java),
        object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker? = null
        },
        unused(ProgressUpdater::class.java),
        unused(ForegroundUpdater::class.java),
    )

    private fun <T : Any> unused(type: Class<T>): T = type.cast(
        Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
            error("${method.name} must not be called")
        },
    )!!
}

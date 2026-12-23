// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.logs

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Every process start, also one for a widget or the tile, must not hold the old logs in memory. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AndroidLogsLoadWhenViewedTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun oldLinesAppearOnlyWhenViewed(
        repository: CoreLogRepository,
        file: File,
        line: String,
        initialize: () -> Unit,
    ) = runBlocking {
        file.writeText("$line\n")
        initialize()
        assertEquals(0, repository.entries.value.count { "old line" in it.message })
        repository.refresh()
        assertEquals(1, repository.entries.value.count { "old line" in it.message })
    }

    @Test
    fun coreLog() = oldLinesAppearOnlyWhenViewed(
        repository = AndroidCoreLogRepository,
        file = context.androidCoreLogErrorFile(),
        line = "2026/12/20 10:00:00 [Warning] old line",
    ) { AndroidCoreLogRepository.initialize(context) }

    @Test
    fun accessLog() = oldLinesAppearOnlyWhenViewed(
        repository = AndroidAccessLogRepository,
        file = context.androidCoreLogAccessFile(),
        line = "2026/12/20 10:00:00 from 127.0.0.1:1 accepted tcp:example.com:443 old line",
    ) { AndroidAccessLogRepository.initialize(context) }
}

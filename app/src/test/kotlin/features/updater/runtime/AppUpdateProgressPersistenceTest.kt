// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.updater.runtime

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.AppState
import app.skipi.app.store.InMemoryAppStateStore
import features.updater.AppUpdateDownloadStatus
import features.updater.AppUpdateInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class AppUpdateProgressPersistenceTest {
    private val update = AppUpdateInfo(
        versionName = "9.9.9", versionCode = 9999, releaseTitle = "r", changelog = "",
        downloadUrl = "https://example.com/a.apk", assetName = "a.apk", apkSizeBytes = 10L, publishedAt = "",
    )

    @Test
    fun downloadProgressIsShownWithoutRewritingTheSettings() {
        val store = InMemoryAppStateStore(
            AppState(availableAppUpdate = update, appUpdateDownloadStatus = AppUpdateDownloadStatus.DOWNLOADING),
        )
        val coordinator = AppUpdateDownloadCoordinator(
            ApplicationProvider.getApplicationContext<Context>(),
            store,
            enabled = true,
        )

        coordinator.markProgress(update, downloadedBytes = 5L, totalBytes = 10L)

        assertEquals(5L, store.currentState.appUpdateDownloadedBytes)
        assertEquals(10L, store.currentState.appUpdateTotalBytes)
        assertEquals(0, store.persistedUpdateCount)
    }
}

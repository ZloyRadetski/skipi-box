// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.skipi.ui.resources.geo.GeoInstallBanner
import app.skipi.ui.resources.geo.GeoInstallItem
import features.resources.runtime.geoInstaller
import kotlinx.coroutines.launch

/** The provider geo files being installed, on top of the home screen; see [GeoInstallBanner]. */
@Composable
fun GeoInstallBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val installer = remember(context) { context.geoInstaller() }
    val downloads by installer.state.collectAsState()
    val scope = rememberCoroutineScope()
    GeoInstallBanner(
        items = downloads.map { GeoInstallItem(it.url, it.name, it.downloadedBytes, it.totalBytes, it.failure) },
        onRetry = { scope.launch { installer.retry() } },
        onDismiss = installer::dismiss,
        modifier = modifier,
    )
}

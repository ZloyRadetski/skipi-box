// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.resources.geo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.ui.components.SkipiIcon
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.geo_install_dismiss_action
import app.skipi.ui.resources.geo_install_failed
import app.skipi.ui.resources.geo_install_progress
import app.skipi.ui.resources.geo_install_retry_action
import app.skipi.ui.resources.geo_install_title
import app.skipi.ui.text.themedFontWeight
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** One provider geo file being installed, or one that could not be ([failure] says why). */
data class GeoInstallItem(
    val url: String,
    val name: String,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = -1,
    val failure: String? = null,
)

/**
 * Shown on top while the geo files a provider names and the app does not bundle are installed: the progress of each,
 * and the ones that failed with Retry. Hosts own the downloads; nothing is shown when [items] is empty.
 */
@Composable
fun GeoInstallBanner(
    items: List<GeoInstallItem>,
    onRetry: () -> Unit,
    onDismiss: (url: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val failed = items.filter { it.failure != null }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    SkipiIcon(
                        imageVector = MiuixIcons.Refresh,
                        contentDescription = null,
                        fallbackTint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(Res.string.geo_install_title),
                    fontSize = 15.sp,
                    fontWeight = themedFontWeight(FontWeight.Bold),
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            items.forEach { item ->
                Spacer(modifier = Modifier.height(10.dp))
                GeoInstallRow(item, onDismiss)
            }
            if (failed.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Button(colors = ButtonDefaults.buttonColorsPrimary(), onClick = onRetry) {
                        Text(text = stringResource(Res.string.geo_install_retry_action), color = MiuixTheme.colorScheme.onPrimary)
                    }
                }
            }
        }
    }
}

@Composable
private fun GeoInstallRow(item: GeoInstallItem, onDismiss: (String) -> Unit) {
    val failure = item.failure
    if (failure != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(Res.string.geo_install_failed, item.name, failure),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onDismiss(item.url) }) {
                SkipiIcon(
                    imageVector = MiuixIcons.Close,
                    contentDescription = stringResource(Res.string.geo_install_dismiss_action),
                    fallbackTint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        return
    }
    val progress = if (item.totalBytes > 0) (item.downloadedBytes.toFloat() / item.totalBytes).coerceIn(0f, 1f) else null
    Text(
        text = stringResource(
            Res.string.geo_install_progress,
            item.name,
            formatGeoBytes(item.downloadedBytes),
            if (item.totalBytes > 0) formatGeoBytes(item.totalBytes) else "?",
        ),
        fontSize = 12.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Spacer(modifier = Modifier.height(4.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(MiuixTheme.colorScheme.surfaceVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress ?: 0.05f)
                .fillMaxHeight()
                .background(MiuixTheme.colorScheme.primary),
        )
    }
}

/** Byte counts as the banner shows them: KB below a megabyte, MB with one decimal above. */
fun formatGeoBytes(bytes: Long): String {
    if (bytes < 1024 * 1024) return "${(bytes.coerceAtLeast(0) + 1023) / 1024} KB"
    val tenths = bytes * 10 / (1024 * 1024)
    return "${tenths / 10}.${tenths % 10} MB"
}

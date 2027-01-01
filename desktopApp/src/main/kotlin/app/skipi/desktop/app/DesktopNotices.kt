// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.skipi.ui.feedback.TipNotifier
import app.skipi.ui.theme.SkipiTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val DesktopNoticeMillis = 7_000L

/** A short message over the window that leaves by itself: what a toast is on Android. */
@Stable
internal class DesktopNotices : TipNotifier {
    /** Not a data class: the same text shown again is a new notice and gets its full time. */
    class Notice(val message: String)

    var current by mutableStateOf<Notice?>(null)
        private set

    override fun show(message: String) {
        if (message.isNotBlank()) current = Notice(message)
    }

    fun dismiss() {
        current = null
    }
}

/**
 * Shows the status messages the user has to know about. The pages keep these lines to themselves, and Home shows
 * none, so a failed connect or refresh used to look like nothing happened.
 */
@Composable
internal fun DesktopFailureNotices(notices: DesktopNotices, vararg messages: () -> String) {
    LaunchedEffect(notices) {
        messages.forEach { read ->
            launch {
                snapshotFlow(read).collect { message -> if (desktopMessageNeedsAttention(message)) notices.show(message) }
            }
        }
    }
}

/** The notice at the bottom of the window; a click dismisses it. Its time runs only while the window is shown. */
@Composable
internal fun DesktopNoticeHost(notices: DesktopNotices) {
    val notice = notices.current ?: return
    LaunchedEffect(notice) {
        delay(DesktopNoticeMillis)
        notices.dismiss()
    }
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = 96.dp), contentAlignment = Alignment.BottomCenter) {
        Text(
            text = notice.message,
            color = SkipiTheme.colors.background,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .shadow(8.dp, shape)
                .clip(shape)
                .background(SkipiTheme.colors.onSurface)
                .clickable { notices.dismiss() }
                .padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}

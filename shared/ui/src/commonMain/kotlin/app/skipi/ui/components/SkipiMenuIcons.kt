// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector

/** The icons of menu rows, in one place so the same command looks the same in every menu and on every platform. */
object SkipiMenuIcons {
    val Chosen: ImageVector get() = Icons.Outlined.CheckCircle
    val NotChosen: ImageVector get() = Icons.Outlined.RadioButtonUnchecked
    val Add: ImageVector get() = Icons.Outlined.Add
    val Subscription: ImageVector get() = Icons.Outlined.RssFeed
    val Server: ImageVector get() = Icons.Outlined.Dns
    val StrategyGroup: ImageVector get() = Icons.Outlined.Hub
    val Chain: ImageVector get() = Icons.Outlined.Link
    val Code: ImageVector get() = Icons.Outlined.Code
    val Edit: ImageVector get() = Icons.Outlined.Edit
    val Share: ImageVector get() = Icons.Outlined.Share
    val Delete: ImageVector get() = Icons.Outlined.Delete
    val DeleteAll: ImageVector get() = Icons.Outlined.DeleteSweep
    val Copy: ImageVector get() = Icons.Outlined.ContentCopy
    val Duplicate: ImageVector get() = Icons.Outlined.LibraryAdd
    val Paste: ImageVector get() = Icons.Outlined.ContentPaste
    val Export: ImageVector get() = Icons.Outlined.FileUpload
    val File: ImageVector get() = Icons.Outlined.FolderOpen
    val Section: ImageVector get() = Icons.Outlined.Folder
    val Download: ImageVector get() = Icons.Outlined.CloudDownload
    val QrCode: ImageVector get() = Icons.Outlined.QrCode
    val QrScan: ImageVector get() = Icons.Outlined.QrCodeScanner
    val Ping: ImageVector get() = Icons.Outlined.Speed
    val Pin: ImageVector get() = Icons.Outlined.PushPin
    val Unpin: ImageVector get() = Icons.Outlined.LocationOff
    val Select: ImageVector get() = Icons.Outlined.Checklist
    val MoveUp: ImageVector get() = Icons.Outlined.ArrowUpward
    val MoveDown: ImageVector get() = Icons.Outlined.ArrowDownward
    val Refresh: ImageVector get() = Icons.Outlined.Refresh
    val RefreshAll: ImageVector get() = Icons.Outlined.Sync
    val Sort: ImageVector get() = Icons.Outlined.SwapVert
    val SortDefault: ImageVector get() = Icons.Outlined.FormatListNumbered
    val SortName: ImageVector get() = Icons.Outlined.SortByAlpha
    val SortProtocol: ImageVector get() = Icons.Outlined.Category
    val Tools: ImageVector get() = Icons.Outlined.Build
    val Restart: ImageVector get() = Icons.Outlined.RestartAlt
    val ResetTunnel: ImageVector get() = Icons.Outlined.SettingsBackupRestore
    val Duplicates: ImageVector get() = Icons.Outlined.FilterNone
    val Invalid: ImageVector get() = Icons.Outlined.ErrorOutline
    val Apps: ImageVector get() = Icons.Outlined.Apps
}

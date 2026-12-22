// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import androidx.compose.ui.graphics.vector.ImageVector
import app.skipi.app.home.ProxyHomeCopyFormat
import app.skipi.app.home.ProxyHomeImportSource
import app.skipi.app.home.ProxyHomeServerKind
import app.skipi.app.home.ProxyHomeServerTool
import app.skipi.app.home.ProxyHomeSortMode
import app.skipi.ui.components.SkipiMenuIcons

/** The icon of a command of the server row menu. */
internal fun serverMenuActionIcon(id: String): ImageVector = when (id) {
    ShareServerActionId -> SkipiMenuIcons.Share
    "copy:" + ProxyHomeCopyFormat.FullJson.name -> SkipiMenuIcons.Code
    "copy:" + ProxyHomeCopyFormat.QrCode.name, "show-qr" -> SkipiMenuIcons.QrCode
    "ping" -> SkipiMenuIcons.Ping
    "edit" -> SkipiMenuIcons.Edit
    "delete" -> SkipiMenuIcons.Delete
    "pin" -> SkipiMenuIcons.Pin
    "unpin" -> SkipiMenuIcons.Unpin
    "select" -> SkipiMenuIcons.Select
    "move-up" -> SkipiMenuIcons.MoveUp
    "move-down" -> SkipiMenuIcons.MoveDown
    "move-to-section" -> SkipiMenuIcons.Section
    else -> SkipiMenuIcons.Copy
}

/** The icon of a command of the Home header menus and the first-run "add" menu. */
internal fun homeMenuActionIcon(id: String): ImageVector {
    val name = id.substringAfter(':')
    return when (id.substringBefore(':')) {
        "add-subscription" -> SkipiMenuIcons.Subscription
        "add-server" -> SkipiMenuIcons.Add
        "server" -> when (name) {
            ProxyHomeServerKind.StrategyGroup.name -> SkipiMenuIcons.StrategyGroup
            ProxyHomeServerKind.ChainProxy.name -> SkipiMenuIcons.Chain
            ProxyHomeServerKind.Custom.name -> SkipiMenuIcons.Code
            else -> SkipiMenuIcons.Server
        }
        "import" -> when (name) {
            ProxyHomeImportSource.QrCode.name -> SkipiMenuIcons.QrScan
            ProxyHomeImportSource.Clipboard.name -> SkipiMenuIcons.Paste
            ProxyHomeImportSource.File.name -> SkipiMenuIcons.File
            else -> SkipiMenuIcons.Edit
        }
        "refresh-subscription" -> SkipiMenuIcons.Refresh
        "refresh-all-subscriptions" -> SkipiMenuIcons.RefreshAll
        "sort" -> when (name) {
            ProxyHomeSortMode.Default.name -> SkipiMenuIcons.SortDefault
            ProxyHomeSortMode.Name.name -> SkipiMenuIcons.SortName
            ProxyHomeSortMode.Latency.name -> SkipiMenuIcons.Ping
            ProxyHomeSortMode.Protocol.name -> SkipiMenuIcons.SortProtocol
            else -> SkipiMenuIcons.Sort
        }
        "tool" -> when (name) {
            ProxyHomeServerTool.RestartService.name -> SkipiMenuIcons.Restart
            ProxyHomeServerTool.ResetTunnel.name -> SkipiMenuIcons.ResetTunnel
            ProxyHomeServerTool.UpdateSubscriptions.name -> SkipiMenuIcons.RefreshAll
            ProxyHomeServerTool.DeleteDuplicateServers.name -> SkipiMenuIcons.Duplicates
            ProxyHomeServerTool.DeleteInvalidServers.name -> SkipiMenuIcons.Invalid
            else -> SkipiMenuIcons.DeleteAll
        }
        else -> SkipiMenuIcons.Tools
    }
}

/** The icon of a command of a group's menu in the group picker. */
internal fun groupMenuActionIcon(id: String): ImageVector = when (id) {
    "test" -> SkipiMenuIcons.Ping
    "edit" -> SkipiMenuIcons.Edit
    "delete" -> SkipiMenuIcons.Delete
    "move-up" -> SkipiMenuIcons.MoveUp
    "move-down" -> SkipiMenuIcons.MoveDown
    else -> SkipiMenuIcons.Tools
}

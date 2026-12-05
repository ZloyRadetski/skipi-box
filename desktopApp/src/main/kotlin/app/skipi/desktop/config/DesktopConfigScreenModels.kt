// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

internal data class DesktopConfigDraft(
    val id: Int?,
    val name: String,
    val content: String,
    val sourceUrl: String,
    val updateLocked: Boolean,
    val lastUpdatedAtMillis: Long,
)

internal enum class DesktopVisualEditorSection {
    Basics,
    PerApp,
    Routing,
    Rules,
    ProxyGroups,
    General,
    Dns,
    Tunnel,
    Network,
    Resources,
}

internal enum class DesktopProxyGroupsReturnTarget {
    TrafficConfigCatalog,
    Routing,
}

internal data class DesktopVisualEditorSession(
    val configId: Int,
    val section: DesktopVisualEditorSection = DesktopVisualEditorSection.Basics,
    val proxyGroupsReturnTarget: DesktopProxyGroupsReturnTarget = DesktopProxyGroupsReturnTarget.Routing,
    val openGroupLine: Int? = null,
    /** The profile as the editor was entered, for throwing the edits away. */
    val opened: features.config.TrafficConfigState? = null,
)

internal class DesktopConfigEditorSaveRejected(message: String) : RuntimeException(message)

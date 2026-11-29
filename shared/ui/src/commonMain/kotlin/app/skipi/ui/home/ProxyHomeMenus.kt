// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home

import app.skipi.app.home.ProxyHomeImportSource

internal fun proxyHomeAddMenuIds(
    canAddSubscription: Boolean,
    canImport: Boolean,
    importSources: Set<ProxyHomeImportSource>,
    canAddServer: Boolean,
): List<String> = buildList {
    if (canAddSubscription) add("add-subscription")
    if (canImport) {
        if (ProxyHomeImportSource.Clipboard in importSources) add("import:" + ProxyHomeImportSource.Clipboard.name)
        if (ProxyHomeImportSource.QrCode in importSources) add("import:" + ProxyHomeImportSource.QrCode.name)
    }
    if (canAddServer) add("add-server")
}

/** Buttons of the first-run Home: shown only while there is no server at all. */
internal data class ProxyHomeEmptyStateActions(
    val paste: Boolean,
    val add: Boolean,
    val scanQr: Boolean,
) {
    val any: Boolean get() = paste || add || scanQr
}

internal fun proxyHomeEmptyStateActions(
    hasAnyServers: Boolean,
    hasSearch: Boolean,
    canAddSubscription: Boolean,
    canImport: Boolean,
    importSources: Set<ProxyHomeImportSource>,
    canAddServer: Boolean,
): ProxyHomeEmptyStateActions {
    if (hasAnyServers || hasSearch) return ProxyHomeEmptyStateActions(paste = false, add = false, scanQr = false)
    return ProxyHomeEmptyStateActions(
        paste = canImport && ProxyHomeImportSource.Clipboard in importSources,
        add = canAddSubscription || canAddServer,
        scanQr = canImport && ProxyHomeImportSource.QrCode in importSources,
    )
}

/** Entries behind the first-run "Add" button: the "+" menu without its import entries. */
internal fun proxyHomeEmptyStateAddMenuIds(
    canAddSubscription: Boolean,
    canAddServer: Boolean,
): List<String> = proxyHomeAddMenuIds(
    canAddSubscription = canAddSubscription,
    canImport = false,
    importSources = emptySet(),
    canAddServer = canAddServer,
)

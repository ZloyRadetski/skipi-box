// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.proxy.DefaultAutoBalancerGroupId
import app.skipi.app.config.toTrafficConfigState
import app.skipi.app.proxy.withReconciledConfigProxyGroups

/** Bridges the latest Desktop config library into the shared generated-group catalogue operation. */
class DesktopTrafficConfigProxyGroupReconciler(
    private val serverRepository: DesktopProxyServerRepository,
    private val readConfigLibrary: () -> DesktopConfigLibrary,
    private val stripLeadingCountryFlag: (String) -> String,
) {
    /** The server repository owns latest-snapshot loading, persistence, and publish-after-save. */
    suspend fun reconcile() {
        serverRepository.updateCatalog { catalog ->
            catalog.withReconciledConfigProxyGroups(
                trafficConfigs = readConfigLibrary().configs.map { profile -> profile.toTrafficConfigState() },
                manualGroupId = DesktopProxyGroupIds.DefaultManualSubscriptionId,
                autoBalancerGroupId = DefaultAutoBalancerGroupId,
                stripLeadingCountryFlag = stripLeadingCountryFlag,
            )
        }
    }
}

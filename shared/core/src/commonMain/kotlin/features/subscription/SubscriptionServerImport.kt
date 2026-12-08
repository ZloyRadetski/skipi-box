// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import features.proxy.server.model.ProxyServer

/** Portable import result for the widespread line-based and Base64 subscription formats. */
data class SubscriptionServerImportResult(
    val urlCount: Int,
    val servers: List<ProxyServer<*>>,
    val rejectedUrlCount: Int,
    /** Sections the payload itself describes (Mihomo `proxy-groups`); null when it describes none. */
    val sections: List<SubscriptionSection>? = null,
)

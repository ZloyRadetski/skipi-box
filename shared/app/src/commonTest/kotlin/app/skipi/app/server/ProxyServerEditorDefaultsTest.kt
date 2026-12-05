// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.server

import engine.network.NetworkDefaults
import features.proxy.server.model.StrategyGroup
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProxyServerEditorDefaultsTest {
    private val opened = StrategyGroup(remarks = "G", subscriptionGroupId = 3)

    @Test
    fun whatTheGroupEditorFillsInByItselfIsNotAChange() {
        val shown = opened.copy(
            probeUrl = NetworkDefaults.CONNECTIVITY_CHECK_URL,
            subscriptionGroupId = null,
            wholeGroupIds = listOf(3),
        )
        assertFalse(ProxyServerEditorController.hasChanges(opened, shown))
    }

    @Test
    fun aTypedValueIsStillAChange() {
        assertTrue(ProxyServerEditorController.hasChanges(opened, opened.copy(probeUrl = "https://example.com/204")))
        assertTrue(ProxyServerEditorController.hasChanges(opened, opened.copy(remarks = "H")))
    }
}

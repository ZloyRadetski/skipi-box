// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.config

import features.config.TrafficConfigState
import features.config.analyzeShadowrocketConfig
import kotlin.test.Test
import kotlin.test.assertEquals

class TrafficConfigRuleDraftOptionsTest {
    private var profile = TrafficConfigState(
        id = 1,
        name = "P",
        rawConfig = "[Rule]\n# skipi-disabled: IP-CIDR,10.0.0.0/8,DIRECT,no-resolve // Local\nFINAL,PROXY\n",
    )

    private val controller = TrafficConfigEditorController(
        TrafficConfigEditorProfileStore { _, transform -> profile = transform(profile); true },
    )

    private fun firstLine() = profile.rawConfig.analyzeShadowrocketConfig().rules.first().raw

    @Test
    fun editingARuleKeepsItSwitchedOffWithItsOptionsAndName() {
        controller.saveRuleDraft(1, TrafficConfigRuleDraft(lineNumber = 2, isFinal = false, type = "IP-CIDR", value = "192.168.0.0/16", policy = "PROXY"))
        assertEquals("# skipi-disabled: IP-CIDR,192.168.0.0/16,PROXY,no-resolve // Local", firstLine())
    }

    @Test
    fun aNewRuleHasNoOptions() {
        controller.saveRuleDraft(1, TrafficConfigRuleDraft(lineNumber = null, isFinal = false, type = "DOMAIN", value = "a.com", policy = "DIRECT"))
        assertEquals("DOMAIN,a.com,DIRECT", profile.rawConfig.analyzeShadowrocketConfig().rules[1].raw)
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShadowrocketDisabledRuleCommentTest {
    private val document = "[Rule]\nDOMAIN,a.com,PROXY // On\n# skipi-disabled: DOMAIN,b.com,DIRECT // Off\nFINAL,PROXY\n"

    private fun rules(text: String) = text.analyzeShadowrocketConfig().rules

    private fun written(name: String, raw: String) =
        TrafficConfigState(id = 1, name = name, rawConfig = raw).withSkipiSettingsInRawConfig().rawConfig

    @Test
    fun aMarkedCommentIsADisabledRuleInItsPlace() {
        val rule = rules(document)[1]
        assertTrue(rule.isDisabled)
        assertEquals(listOf("DOMAIN", "b.com", "DIRECT", "Off"), listOf(rule.type, rule.value, rule.policy, rule.remarks))
        assertEquals(3, rule.lineNumber)
        assertEquals("# skipi-disabled: DOMAIN,b.com,DIRECT // Off", rule.toShadowrocketLine())
        assertTrue(document.analyzeShadowrocketConfig().diagnostics.isEmpty())
    }

    @Test
    fun logicalRulesAndOtherOptionsSurviveBeingSwitched() {
        listOf("OR,((DOMAIN,a.com),(DST-PORT,443)),DIRECT", "IP-CIDR,10.0.0.0/8,DIRECT,no-resolve // Local").forEach { line ->
            val off = rules("[Rule]\n$line\n").single().withDisabled(true)
            assertEquals("# skipi-disabled: $line", off)
            assertEquals(line, rules("[Rule]\n$off\n").single().withDisabled(false))
        }
    }

    @Test
    fun ordinaryCommentsAndCommentsOutsideRulesAreLeftAlone() {
        val text = "[General]\n# skipi-disabled: DOMAIN,a.com,DIRECT\n[Rule]\n# DOMAIN,b.com,DIRECT\n# skipi-disabled: nonsense\n"
        assertTrue(rules(text).isEmpty())
        assertTrue(text.analyzeShadowrocketConfig().diagnostics.isEmpty())
    }

    @Test
    fun reorderingMovesTheMarkedLine() {
        assertEquals(
            "[Rule]\n# skipi-disabled: DOMAIN,b.com,DIRECT // Off\nDOMAIN,a.com,PROXY // On\nFINAL,PROXY\n",
            document.withShadowrocketRulesReordered(1, 0),
        )
    }

    @Test
    fun anOldOptionIsRewrittenAsACommentWithTheSettings() {
        val result = written("P", "[Rule]\n# note\nDOMAIN,b.com,DIRECT,skipi-disabled // Off\nFINAL,PROXY\n")
        assertTrue(result.startsWith("[Rule]\n# note\n# skipi-disabled: DOMAIN,b.com,DIRECT // Off\nFINAL,PROXY\n"), result)
    }

    @Test
    fun theNameCommentFollowsTheProfileName() {
        val result = written("New", "#!profile-name=Old\n# about names\n[General]\n")
        assertTrue(result.startsWith("#!profile-name=New\n# about names\n"), result)
    }

    @Test
    fun noNameCommentIsAddedOrBlanked() {
        assertEquals(null, written("New", "[General]\n").profileNameComment())
        assertEquals("Keep", written("", "#profile-name: Keep\n").profileNameComment())
    }
}

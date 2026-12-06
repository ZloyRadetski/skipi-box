// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.config

import kotlin.test.Test
import kotlin.test.assertEquals

/** The screen names a problem in the user's language, so the parser says which problem it is, not only in English. */
class ShadowrocketDiagnosticKindTest {
    @Test
    fun eachProblemSaysWhichItIs() {
        val text = """
            [General]
            not a setting
            [Rule]
            FINAL,DIRECT
            DOMAIN-SUFFIX,example.com,PROXY
            FINAL,PROXY
            not a rule
            [Proxy Group]
            not a group
        """.trimIndent()
        val kinds = text.analyzeShadowrocketConfig().diagnostics.map { it.kind }.toSet()
        assertEquals(
            setOf(
                ShadowrocketConfigDiagnosticKind.InvalidGeneralSetting,
                ShadowrocketConfigDiagnosticKind.UnparsedRule,
                ShadowrocketConfigDiagnosticKind.UnparsedProxyGroup,
                ShadowrocketConfigDiagnosticKind.DuplicateFinalRule,
                ShadowrocketConfigDiagnosticKind.FinalRuleNotLast,
            ),
            kinds,
        )
    }
}

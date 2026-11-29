// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.config

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.skipi.app.config.TrafficConfigEditorController
import app.skipi.app.config.TrafficConfigEditorProfileStore
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.routing_table_toggle
import app.skipi.ui.theme.LocalAppColors
import app.skipi.ui.theme.ProvideSkipiTheme
import features.config.TrafficConfigState
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SkipiRoutingTableToggleSemanticsTest {
    @Test
    fun eachRuleSwitchSaysWhichRuleItEnables() = runComposeUiTest {
        val profile = TrafficConfigState(
            id = 1,
            name = "Example",
            rawConfig = "[Rule]\n" +
                "DOMAIN-SUFFIX,example.com,DIRECT // First\n" +
                "DOMAIN-SUFFIX,example.org,PROXY // Second\n" +
                "FINAL,PROXY\n",
        )
        val controller = TrafficConfigEditorController(
            object : TrafficConfigEditorProfileStore {
                override fun update(profileId: Int, transform: (TrafficConfigState) -> TrafficConfigState): Boolean = false
            },
        )
        setContent {
            ProvideSkipiTheme(colors = LocalAppColors.current) {
                Box(Modifier.size(1000.dp, 700.dp)) {
                    SkipiTrafficConfigRoutingTable(
                        profile = profile,
                        controller = controller,
                        state = rememberSkipiRoutingTableState(profile.id),
                        contentPadding = PaddingValues(0.dp),
                        onPickPolicy = {},
                        onEditRule = {},
                        onImport = {},
                    )
                }
            }
        }
        waitForIdle()
        val template = runBlocking { getString(Res.string.routing_table_toggle) }

        for (name in listOf("First", "Second")) {
            val label = template.replace("{name}", name)
            assertEquals(
                1,
                onAllNodes(isToggleable() and hasContentDescription(label)).fetchSemanticsNodes().size,
                "no switch is labelled \"$label\"",
            )
        }
    }
}

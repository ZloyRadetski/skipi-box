// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.desktop_vpn_autostart_failed
import app.skipi.ui.resources.settings_launch_on_login_title
import app.skipi.ui.theme.ProvideSkipiTheme
import app.skipi.ui.theme.SkipiVisualProfile
import app.skipi.ui.theme.resolveBaseAppearanceColors
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** REQ-27: a failed autostart registration is shown to the user instead of being dropped with the save. */
class DesktopVpnSettingsMessageTest {
    private var frameTimeNanos = 1_000_000_000L

    @Test
    fun aFailedAutostartRegistrationIsReported() = runBlocking<Unit> {
        val title = getString(Res.string.settings_launch_on_login_title)
        val expected = getString(Res.string.desktop_vpn_autostart_failed, "registry locked")
        val messages = CopyOnWriteArrayList<String>()
        val scene = ImageComposeScene(width = 1100, height = 2400)
        try {
            scene.setContent {
                ProvideSkipiTheme(
                    colors = resolveBaseAppearanceColors(isDark = true),
                    fontFamily = null,
                    fontSizeMode = null,
                    fontWeightMode = null,
                    visualProfile = SkipiVisualProfile.Desktop,
                ) {
                    DesktopVpnSettings(
                        settings = DesktopAppSettings(),
                        tunUnavailableReason = null,
                        onBack = {},
                        onPersist = { _, _ -> },
                        onMessage = { messages += it },
                        onApplyLaunchOnLogin = { Result.failure(IllegalStateException("registry locked")) },
                        onOpenNetworkAutomation = {},
                        contentPadding = PaddingValues(0.dp),
                    )
                }
            }
            var target: SemanticsNode? = null
            repeat(100) {
                if (target == null) {
                    render(scene)
                    target = nodes(scene)
                        .firstOrNull { node ->
                            node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.any { it.text == title }
                        }
                        ?.let { node -> generateSequence(node) { it.parent } }
                        ?.firstOrNull { it.config.contains(SemanticsActions.OnClick) }
                    delay(10)
                }
            }
            val row = assertNotNull(target, "Expected a clickable '$title' row")
            assertNotNull(row.config[SemanticsActions.OnClick].action).invoke()

            repeat(200) {
                if (messages.isEmpty()) {
                    render(scene)
                    delay(10)
                }
            }

            assertEquals(listOf(expected), messages.toList())
        } finally {
            scene.close()
        }
    }

    private fun nodes(scene: ImageComposeScene): Sequence<SemanticsNode> =
        scene.semanticsOwners.asSequence().flatMap { owner -> owner.unmergedRootSemanticsNode.withDescendants() }

    private fun SemanticsNode.withDescendants(): Sequence<SemanticsNode> = sequence {
        yield(this@withDescendants)
        children.forEach { yieldAll(it.withDescendants()) }
    }

    private fun render(scene: ImageComposeScene) {
        frameTimeNanos += 16_666_667L
        scene.render(frameTimeNanos).close()
    }
}

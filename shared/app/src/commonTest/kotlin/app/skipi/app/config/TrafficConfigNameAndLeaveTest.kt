// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.config

import features.config.TrafficConfigState
import features.config.analyzeShadowrocketConfig
import features.config.defaultShadowrocketConfig
import features.config.withSkipiSettingsInRawConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrafficConfigNameAndLeaveTest {
    private var profile = TrafficConfigState(id = 1, name = "Old", rawConfig = defaultShadowrocketConfig())
        .withSkipiSettingsInRawConfig()

    private val controller = TrafficConfigEditorController(
        TrafficConfigEditorProfileStore { _, transform -> profile = transform(profile); true },
    )

    private fun imported(content: String) = importTrafficConfigDocument(
        trafficConfigs = emptyList(),
        nextTrafficConfigId = 1,
        activeTrafficConfigId = 0,
        content = content,
        activate = false,
    ).trafficConfigs.single().name

    @Test
    fun everySpellingOfTheNameCommentNamesAnImportedProfile() {
        listOf("#profile-name: Mine", "# profile-name: Mine", "#profile-name = Mine", "#profile-name Mine", "#!profile-name=Mine")
            .forEach { comment -> assertEquals("Mine", imported("$comment\n[General]\n"), comment) }
    }

    @Test
    fun theNameCommentWinsOverTheSectionAndOtherCommentsMentioningNames() {
        assertEquals("Mine", imported("# rule names: none\n#profile-name: Mine\n[SKIPI]\nprofile-name = Theirs\n"))
    }

    @Test
    fun aRefreshTakesTheNameComment() {
        val refreshed = TrafficConfigProfileRefreshOperations.apply(
            current = profile,
            normalizedDocument = "#profile-name: Fresh\n[General]\n",
            capturedUrl = "https://example.com/c",
            timestamp = 1L,
            mode = TrafficConfigProfileRefreshMode.Automatic,
        )
        assertEquals("Fresh", refreshed.name)
    }

    @Test
    fun aNameWrittenInTheRawTextRenamesTheProfile() {
        controller.saveRaw(1, "#profile-name: Typed\n" + profile.rawConfig)
        assertEquals("Typed", profile.name)
        assertTrue(profile.rawConfig.contains("profile-name = Typed"))

        controller.saveRaw(1, profile.rawConfig.replace("profile-name = Typed", "profile-name = Section"))
        assertEquals("Section", profile.name)
    }

    @Test
    fun anUntouchedOldCommentDoesNotUndoARename() {
        controller.saveRaw(1, "#profile-name: Typed\n" + profile.rawConfig)
        profile = profile.copy(name = "Renamed").withSkipiSettingsInRawConfig()
        controller.saveRaw(1, profile.rawConfig)
        assertEquals("Renamed", profile.name)
    }

    @Test
    fun renamingOutsideTheTextUpdatesTheNameComment() {
        controller.saveRaw(1, "#profile-name: Typed\n" + profile.rawConfig)
        profile = updateTrafficConfigProfile(listOf(profile), 1) { it.copy(name = "Renamed") }.single()
        assertTrue(profile.rawConfig.startsWith("#profile-name: Renamed\n"), profile.rawConfig)
        assertEquals("Renamed", profile.name)
    }

    @Test
    fun savingSectionsWithoutEditingThemIsNotAChange() {
        val opened = profile
        val general = opened.rawConfig.analyzeShadowrocketConfig().general
        controller.saveGeneral(1, general["ipv6"] == "true", general["prefer-ipv6"] == "true")
        controller.saveDns(1, profile.androidSettings)
        controller.saveTunnel(1, profile.androidSettings, profile.androidSettings.muxConcurrency)
        controller.saveNetworkActivation(1, profile.networkActivation.enabled, profile.networkActivation.transport)
        assertFalse(controller.hasChanges(opened, profile))
    }

    @Test
    fun editsAreDetectedAndCanBeThrownAway() {
        val opened = profile
        controller.setRoutingFinalPolicy(1, "DIRECT")
        assertTrue(controller.hasChanges(opened, profile))
        controller.restore(opened)
        assertEquals(opened, profile)
    }
}

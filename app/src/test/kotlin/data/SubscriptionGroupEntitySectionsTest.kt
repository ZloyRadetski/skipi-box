// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package data

import app.SubscriptionGroupState
import features.subscription.SubscriptionSection
import features.subscription.SubscriptionSectionEdits
import features.subscription.SubscriptionSectionLook
import kotlin.test.assertEquals
import org.junit.Test

class SubscriptionGroupEntitySectionsTest {
    @Test
    fun sectionsAndEditsAreKeptInTheirRow() {
        val group = SubscriptionGroupState(
            id = 3,
            name = "Provider",
            url = "https://example.test/sub",
            userAgent = "",
            updateInterval = "",
            enabled = true,
            sections = listOf(SubscriptionSection(id = "yt", title = "YouTube", icon = "youtube", servers = listOf("YT *"))),
            sectionEdits = SubscriptionSectionEdits(looks = mapOf("yt" to SubscriptionSectionLook(title = "Ютуб"))),
        )

        val restored = SubscriptionGroupEntity.from(position = 0, group = group).toState()

        assertEquals(group.sections, restored.sections)
        assertEquals(group.sectionEdits, restored.sectionEdits)
    }

    @Test
    fun aRowWithoutSectionsReadsAsNone() {
        val group = SubscriptionGroupState(id = 3, name = "P", url = "", userAgent = "", updateInterval = "", enabled = true)

        val entity = SubscriptionGroupEntity.from(position = 0, group = group)

        assertEquals("", entity.sections)
        assertEquals("", entity.sectionEdits)
        assertEquals(emptyList(), entity.toState().sections)
        assertEquals(group.sectionEdits, entity.toState().sectionEdits)
    }
}

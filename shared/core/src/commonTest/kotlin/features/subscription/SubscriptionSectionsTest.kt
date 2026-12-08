// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.subscription

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubscriptionSectionsTest {

    @Test
    fun aManifestNamesItsSectionsInOrderWithTheirDefaults() {
        val sections = parseSubscriptionSections(
            """
            {"v":1,"sections":[
              {"id":"yt","title":"YouTube без рекламы","icon":"youtube","servers":["YT *"]},
              {"title":"ГосУслуги","icon":"🏛","collapsed":false,"servers":["Москва","Питер"]}
            ]}
            """.trimIndent(),
        )

        assertEquals(
            listOf(
                SubscriptionSection(id = "yt", title = "YouTube без рекламы", icon = "youtube", collapsed = true, servers = listOf("YT *")),
                SubscriptionSection(id = "госуслуги", title = "ГосУслуги", icon = "🏛", collapsed = false, servers = listOf("Москва", "Питер")),
            ),
            sections,
        )
    }

    @Test
    fun aBareArrayAndASingleServerStringAreAccepted() {
        val sections = parseSubscriptionSections("""[{"title":"Торренты","servers":"*P2P*"}]""")

        assertEquals(listOf(SubscriptionSection(id = "торренты", title = "Торренты", servers = listOf("*P2P*"))), sections)
    }

    @Test
    fun sectionsWithoutATitleAreSkippedAndRepeatedIdsGetASuffix() {
        val sections = parseSubscriptionSections(
            """{"sections":[{"servers":["a"]},{"title":"  "},{"title":"Games"},{"title":"games"},{"id":"games","title":"More"}]}""",
        )

        assertEquals(listOf("games", "games-2", "games-3"), sections?.map { it.id })
        assertEquals(listOf("Games", "games", "More"), sections?.map { it.title })
    }

    @Test
    fun whatIsNotAManifestGivesNull() {
        assertNull(parseSubscriptionSections(""))
        assertNull(parseSubscriptionSections("not json"))
        assertNull(parseSubscriptionSections("""{"sections":"nope"}"""))
        assertNull(parseSubscriptionSections("""{"other":[]}"""))
        assertNull(parseSubscriptionSections("[" + "1,".repeat(40_000) + "1]"))
    }

    @Test
    fun limitsCapSectionsTitlesServersAndIcons() {
        val manyServers = (1..2_100).joinToString(",") { "\"s$it\"" }
        val manifest = buildString {
            append("""{"sections":[""")
            append("""{"title":"${"T".repeat(100)}","icon":"${"x".repeat(20_000)}","servers":[$manyServers]}""")
            repeat(60) { append(""",{"title":"S$it"}""") }
            append("]}")
        }

        val sections = parseSubscriptionSections(manifest)!!

        assertEquals(SubscriptionSectionLimits.MaxSections, sections.size)
        assertEquals(SubscriptionSectionLimits.MaxTitleLength, sections.first().title.length)
        assertEquals("", sections.first().icon)
        assertEquals(SubscriptionSectionLimits.MaxServersPerSection, sections.first().servers.size)
    }

    @Test
    fun namesMatchIgnoringCaseAndOuterSpacesAndStarMatchesAnyText() {
        assertTrue(subscriptionServerNameMatches("Москва", " москва "))
        assertFalse(subscriptionServerNameMatches("Москва", "Москва 2"))
        assertTrue(subscriptionServerNameMatches("YT *", "YT Германия"))
        assertTrue(subscriptionServerNameMatches("*P2P*", "NL P2P fast"))
        assertTrue(subscriptionServerNameMatches("*", "anything"))
        assertTrue(subscriptionServerNameMatches("a*b*c", "a-xx-b-yy-c"))
        assertFalse(subscriptionServerNameMatches("a*b*c", "a-xx-c"))
        assertFalse(subscriptionServerNameMatches("", "x"))
        // Regex characters are plain text.
        assertTrue(subscriptionServerNameMatches("DE (1)", "DE (1)"))
        assertFalse(subscriptionServerNameMatches("DE.1", "DEx1"))
    }

    @Test
    fun storedSectionsRoundTripAndBrokenStorageReadsAsNone() {
        val sections = listOf(SubscriptionSection(id = "yt", title = "YouTube", icon = "youtube", collapsed = false, servers = listOf("YT *")))

        assertEquals(sections, decodeStoredSubscriptionSections(encodeStoredSubscriptionSections(sections)))
        assertEquals("", encodeStoredSubscriptionSections(emptyList()))
        assertEquals(emptyList(), decodeStoredSubscriptionSections(""))
        assertEquals(emptyList(), decodeStoredSubscriptionSections("{broken"))
    }

    @Test
    fun theHeaderCarriesTheManifestPlainOrInBase64() {
        val manifest = """{"sections":[{"title":"Игры","servers":["Турция"]}]}"""
        val plain = SubscriptionFetchResponse(body = "vless://u@h:1#Турция", headers = mapOf("Skipi-Sections" to manifest))
        val encoded = SubscriptionFetchResponse(body = "vless://u@h:1#Турция", headers = mapOf("skipi-sections" to "base64:${manifest.base64()}"))

        assertEquals(listOf("Игры"), plain.subscriptionMetadata().sections?.map { it.title })
        assertEquals(listOf("Игры"), encoded.subscriptionMetadata().sections?.map { it.title })
    }

    @Test
    fun aBodyLineCarriesTheManifestAlsoInsideABase64Body() {
        val manifest = """{"sections":[{"title":"Игры","servers":["Турция"]}]}"""
        val listBody = "#skipi-sections: base64:${manifest.base64()}\nvless://u@h:1#Турция"
        val yamlBody = "#skipi-sections: $manifest\nproxies:\n  - name: Турция\n"
        val base64Body = listBody.base64()

        assertEquals(listOf("Игры"), SubscriptionFetchResponse(body = listBody).subscriptionMetadata().sections?.map { it.title })
        assertEquals(listOf("Игры"), SubscriptionFetchResponse(body = yamlBody).subscriptionMetadata().sections?.map { it.title })
        assertEquals(listOf("Игры"), SubscriptionFetchResponse(body = base64Body).subscriptionMetadata().sections?.map { it.title })
    }

    @Test
    fun theHeaderWinsOverTheBodyAndNoManifestGivesNull() {
        val response = SubscriptionFetchResponse(
            body = """#skipi-sections: {"sections":[{"title":"Body"}]}""",
            headers = mapOf("skipi-sections" to """{"sections":[{"title":"Header"}]}"""),
        )

        assertEquals(listOf("Header"), response.subscriptionMetadata().sections?.map { it.title })
        assertNull(SubscriptionFetchResponse(body = "vless://u@h:1#A").subscriptionMetadata().sections)
        assertNull(SubscriptionFetchResponse(body = "#skipi-sections: nonsense").subscriptionMetadata().sections)
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun String.base64(): String = Base64.encode(encodeToByteArray())
}

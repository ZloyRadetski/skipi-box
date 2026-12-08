// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home.sections

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SectionIconKindTest {
    @Test
    fun eachFormOfIconIsRecognised() {
        assertEquals(SectionIconKind.Brand("youtube"), sectionIconKind("youtube"))
        assertEquals(SectionIconKind.Brand("googlegemini"), sectionIconKind("Gemini"))
        assertEquals(SectionIconKind.Brand("x"), sectionIconKind("twitter"))
        assertEquals(SectionIconKind.General("bank"), sectionIconKind("bank"))
        assertEquals(SectionIconKind.General("bank"), sectionIconKind("gov"))
        assertEquals(SectionIconKind.Flag("de"), sectionIconKind("flag:DE"))
        assertEquals(SectionIconKind.Emoji("🏛"), sectionIconKind(" 🏛 "))
        assertEquals(SectionIconKind.Default, sectionIconKind(""))
        assertEquals(SectionIconKind.Default, sectionIconKind("no-such-icon"))
        assertEquals(SectionIconKind.Default, sectionIconKind("flag:deu"))
    }

    @Test
    fun aPictureIsDecodedFromItsBase64AndAnythingElseIsTheDefault() {
        val png = sectionIconKind("data:image/png;base64,iVBORw0KGgo=")
        assertIs<SectionIconKind.Picture>(png)
        assertEquals(listOf(0x89, 0x50, 0x4E, 0x47), png.bytes.take(4).map { it.toInt() and 0xFF })

        assertEquals(SectionIconKind.Default, sectionIconKind("data:image/svg+xml;base64,PHN2Zz4="))
        assertEquals(SectionIconKind.Default, sectionIconKind("data:image/png;base64,***"))
        assertEquals(SectionIconKind.Default, sectionIconKind("https://example.com/icon.png"))
    }

    @Test
    fun everyNamedIconHasADrawing() {
        assertTrue(SectionIconNames.brands.all { it in SectionBrandIcons })
        assertTrue(SectionIconNames.general.isNotEmpty())
    }
}

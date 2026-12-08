// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class GeoDatFileTest {
    @Test
    fun trimmingKeepsTheAskedEntriesByteForByteInTheirOrder() {
        val ru = geoEntry("RU", 300)
        val google = geoEntry("GOOGLE", 20_000)
        val ads = geoEntry("CATEGORY-ADS-ALL", 5)
        val file = geoDat(ru, google, ads)

        val output = ByteArrayOutputStream()
        val found = GeoDatFile.trim(ByteArrayInputStream(file), setOf("category-ads-all", "ru", "missing"), output)

        assertEquals(setOf("ru", "category-ads-all"), found)
        assertContentEquals(ru + ads, output.toByteArray())
    }

    @Test
    fun aTrimmedFileListsOnlyItsCategories() {
        val output = ByteArrayOutputStream()
        GeoDatFile.trim(ByteArrayInputStream(geoDat(geoEntry("A", 1), geoEntry("B", 2), geoEntry("C", 3))), setOf("c", "a"), output)
        assertEquals(listOf("a", "c"), GeoDatFile.codes(ByteArrayInputStream(output.toByteArray())))
    }

    @Test
    fun codesAreReadInFileOrderInLowercase() {
        assertEquals(listOf("ru", "google"), GeoDatFile.codes(ByteArrayInputStream(geoDat(geoEntry("RU", 10), geoEntry("Google", 70_000)))))
    }

    @Test
    fun somethingThatIsNotAGeoFileHasNoCodes() {
        assertEquals(emptyList(), GeoDatFile.codes(ByteArrayInputStream("<html>not found</html>".encodeToByteArray())))
        assertEquals(emptyList(), GeoDatFile.codes(ByteArrayInputStream(ByteArray(0))))
    }
}

/** A GeoSite/GeoIP entry as the file holds it: field 1, its length, then country_code and [bodySize] bytes of domains. */
internal fun geoEntry(code: String, bodySize: Int): ByteArray {
    val payload = ByteArrayOutputStream().apply {
        write(0x0A); writeVarint(code.length); write(code.encodeToByteArray())
        write(0x12); writeVarint(bodySize); write(ByteArray(bodySize) { (it % 251).toByte() })
    }.toByteArray()
    return ByteArrayOutputStream().apply { write(0x0A); writeVarint(payload.size); write(payload) }.toByteArray()
}

internal fun geoDat(vararg entries: ByteArray): ByteArray =
    entries.fold(ByteArray(0)) { all, entry -> all + entry }

private fun ByteArrayOutputStream.writeVarint(value: Int) {
    var rest = value
    while (rest >= 0x80) {
        write((rest and 0x7F) or 0x80)
        rest = rest ushr 7
    }
    write(rest)
}

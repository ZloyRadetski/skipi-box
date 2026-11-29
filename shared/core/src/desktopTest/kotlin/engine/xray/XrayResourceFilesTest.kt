// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package engine.xray

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class XrayResourceFilesTest {
    private val dataDir: File = Files.createTempDirectory("xray-resources").toFile()

    @AfterTest
    fun cleanUp() {
        dataDir.deleteRecursively()
    }

    @Test
    fun findsATagIgnoringCase() {
        writeGeoDat("geosite.dat", "OpenAI")
        val warnings = mutableListOf<String>()
        val lookup = fileSystemXrayResourceTagLookup(dataDir, warnings::add)

        assertTrue(lookup("geosite.dat", "openai", "geosite:openai"))
        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun reportsAMissingTagAndAMissingOrEmptyFile() {
        writeGeoDat("geoip.dat", "US")
        File(dataDir, "empty.dat").writeBytes(byteArrayOf())
        val warnings = mutableListOf<String>()
        val lookup = fileSystemXrayResourceTagLookup(dataDir, warnings::add)

        assertFalse(lookup("geoip.dat", "missing", "geoip:missing"))
        assertFalse(lookup("empty.dat", "tag", "ext:empty.dat:tag"))
        assertFalse(lookup("absent.dat", "tag", "ext:absent.dat:tag"))
        assertEquals(
            listOf(
                "Geo tag 'missing' not found in 'geoip.dat', skipping rule 'geoip:missing' to prevent Xray crash",
                "Resource file 'empty.dat' not found or empty in '${dataDir.path}', skipping rule 'ext:empty.dat:tag' to prevent Xray crash",
                "Resource file 'absent.dat' not found or empty in '${dataDir.path}', skipping rule 'ext:absent.dat:tag' to prevent Xray crash",
            ),
            warnings,
        )
    }

    @Test
    fun aBlankTagIsNeverFound() {
        val warnings = mutableListOf<String>()

        assertFalse(fileSystemXrayResourceTagLookup(dataDir, warnings::add)("geoip.dat", " ", "geoip: "))
        assertEquals(emptyList<String>(), warnings)
    }

    @Test
    fun aResourceFileCountsOnlyWhenItHasContent() {
        writeGeoDat("custom.dat", "tag")
        File(dataDir, "empty.dat").writeBytes(byteArrayOf())

        assertTrue(hasXrayResourceFile(dataDir, "custom.dat"))
        assertFalse(hasXrayResourceFile(dataDir, "empty.dat"))
        assertFalse(hasXrayResourceFile(dataDir, "absent.dat"))
    }

    private fun writeGeoDat(fileName: String, vararg tags: String) {
        val entries = tags.map { tag ->
            val tagBytes = tag.encodeToByteArray()
            val entry = byteArrayOf(0x0a, tagBytes.size.toByte()) + tagBytes
            byteArrayOf(0x0a, entry.size.toByte()) + entry
        }
        File(dataDir, fileName).writeBytes(entries.fold(byteArrayOf()) { bytes, entry -> bytes + entry })
    }
}

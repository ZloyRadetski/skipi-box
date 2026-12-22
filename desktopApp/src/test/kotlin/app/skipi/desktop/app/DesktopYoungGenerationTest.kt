// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.io.File
import java.lang.management.ManagementFactory
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Every frame leaves small Java wrappers that hold Skia's native memory (paragraphs, paints, pictures). They die within
// a few frames, so a young collection can free them, unless they did not fit the survivor space: then they move to the
// old generation and their native memory waits for a full collection. Resizing a 2560x1440 window for 15 s grew the
// native heap 34 -> 124 MB that way, and 37 -> 50 MB once they fitted.
class DesktopYoungGenerationTest {
    @Test
    fun whatAFewFramesKeepAliveDiesYoungWithThePackagedHeapFlags() {
        val flags = packagedHeapFlags()
        assertTrue("-XX:+UseSerialGC" in flags && flags.any { it.startsWith("-Xmn") }, "heap flags not found: $flags")

        val java = File(System.getProperty("java.home"), "bin/java").path
        val process = ProcessBuilder(
            listOf(java) + flags + listOf("-cp", System.getProperty("java.class.path"), FrameGarbage::class.java.name),
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(30, TimeUnit.SECONDS), "the probe did not end")
        assertEquals(0, process.exitValue(), output)

        val promotedKilobytes = output.trim().lines().last().toLong()
        assertTrue(promotedKilobytes < 8 * 1_024, "$promotedKilobytes KB of short-lived objects reached the old generation")
    }

    /** The heap sizing flags of the packaged app, as desktopApp/build.gradle.kts passes them. */
    private fun packagedHeapFlags(): List<String> =
        Regex("^\\s*\"(-X(?:m[xsn]\\w+|X:[^\"]*(?:SerialGC|Survivor|Tenuring)[^\"]*))\"", RegexOption.MULTILINE)
            .findAll(File("build.gradle.kts").readText())
            .map { it.groupValues[1] }
            .toList()
}

/** Draws "frames" of 100 KB of small objects, of which the last 15 are alive, and prints how much was promoted (KB). */
internal object FrameGarbage {
    @JvmStatic
    fun main(args: Array<String>) {
        val old = ManagementFactory.getMemoryPoolMXBeans().first { it.name.contains("Tenured") }
        val alive = ArrayDeque<List<ByteArray>>()
        val before = old.usage.used
        repeat(3_000) {
            alive.addLast(List(1_000) { ByteArray(80) })
            if (alive.size > 15) alive.removeFirst()
        }
        println((old.usage.used - before) / 1_024)
    }
}

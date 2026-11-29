// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse

/** REQ-14: a native library lying in the working directory is never picked up (library hijacking). */
class DesktopCoreRuntimeWorkingDirectoryTest {
    @Test
    fun discoveryIgnoresResourcesInTheWorkingDirectory() {
        val workingDirectory = Files.createTempDirectory("skipi-core-cwd-")
        val planted = Files.createDirectories(workingDirectory.resolve("resources"))
        listOf("skipicore.dll", "libskipicore.so", "libskipicore.dylib", "geoip.dat", "geosite.dat").forEach { name ->
            Files.writeString(planted.resolve(name), name)
        }
        val properties = listOf("user.dir", "skipi.core.runtime.dir", "compose.application.resources.dir")
        val saved = properties.associateWith { System.getProperty(it) }
        try {
            System.clearProperty("skipi.core.runtime.dir")
            System.clearProperty("compose.application.resources.dir")
            System.setProperty("user.dir", workingDirectory.toString())

            val found = DesktopCoreRuntimes.discover().getOrNull()?.directory

            assertFalse(found == planted.toAbsolutePath().normalize(), "the runtime was loaded from $found")
        } finally {
            saved.forEach { (name, value) ->
                if (value == null) System.clearProperty(name) else System.setProperty(name, value)
            }
            workingDirectory.toFile().deleteRecursively()
        }
    }
}

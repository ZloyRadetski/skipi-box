// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileCheckerListStoreTest {
    @Test
    fun aWrittenFileIsReadBackAndAMissingOneIsNothing() {
        val dir = Files.createTempDirectory("checker").toFile().resolve("nested")
        val store = FileCheckerListStore(dir)
        assertNull(store.read("ru.json"))

        store.write("ru.json", "{\"version\": 2}")
        store.write("ru.json", "{\"version\": 3}")
        assertEquals("{\"version\": 3}", FileCheckerListStore(dir).read("ru.json"))
        assertEquals(listOf("ru.json"), dir.list()?.toList())
        dir.parentFile.deleteRecursively()
    }

    @Test
    fun aNameCannotLeaveTheFolder() {
        val dir = Files.createTempDirectory("checker").toFile()
        val store = FileCheckerListStore(dir)
        store.write("../escape.json", "x")
        assertNull(store.read("../escape.json"))
        assertEquals(false, dir.parentFile.resolve("escape.json").exists())
        dir.deleteRecursively()
    }
}

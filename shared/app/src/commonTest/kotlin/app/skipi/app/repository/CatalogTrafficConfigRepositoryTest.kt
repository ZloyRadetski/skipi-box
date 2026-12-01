// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.repository

import app.skipi.app.model.TrafficConfigRecord
import data.repository.toTrafficConfigRecord
import features.config.TrafficConfigState
import features.config.newAndroidTrafficConfig
import features.config.withSkipiSettingsInRawConfig
import features.config.withSkipiSettingsReadFromRawConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The traffic profile rules both hosts share, as Android defines them; storage only reads and writes. */
class CatalogTrafficConfigRepositoryTest {
    private class MemoryStorage(initial: TrafficConfigCatalog) : TrafficConfigStorage {
        var stored = initial
        private val mutableConfigs = MutableStateFlow(initial.profiles.map { it.toTrafficConfigRecord() })
        override val configs: StateFlow<List<TrafficConfigRecord>> = mutableConfigs
        override fun update(transform: (TrafficConfigCatalog) -> TrafficConfigCatalog) {
            stored = transform(stored)
            mutableConfigs.value = stored.profiles.map { it.toTrafficConfigRecord() }
        }
    }

    private fun profile(id: Int): TrafficConfigState = newAndroidTrafficConfig(id, "P$id", "[General]\nloglevel = info\n")
        .copy(lastUpdatedAtMillis = 100L + id)
        .withSkipiSettingsInRawConfig()

    private val initial = TrafficConfigCatalog(listOf(profile(1), profile(2), profile(3)), nextId = 9, activeId = 2)
    private val storage = MemoryStorage(initial)
    private var reconciled = 0
    private val repository = CatalogTrafficConfigRepository(storage) { reconciled++ }

    @Test
    fun anEditedProfileKeepsItsPlaceItsUpdateTimeAndTheSelection() = runTest {
        repository.upsert(profile(1).toTrafficConfigRecord().copy(name = "Renamed"))

        assertEquals(listOf(1, 2, 3), storage.stored.profiles.map { it.id })
        assertEquals("Renamed", storage.stored.profiles.first().name)
        assertEquals(101L, storage.stored.profiles.first().lastUpdatedAtMillis)
        assertEquals(initial.profiles.drop(1), storage.stored.profiles.drop(1))
        assertEquals(2, storage.stored.activeId)
        assertEquals(9, storage.stored.nextId)
        assertEquals(1, reconciled)
    }

    @Test
    fun theSettingsAreReadAgainFromAChangedDocument() = runTest {
        val sniffing = profile(1).androidSettings.enableSniffing
        val document = profile(1)
            .let { it.copy(androidSettings = it.androidSettings.copy(enableSniffing = !sniffing)) }
            .withSkipiSettingsInRawConfig()
            .rawConfig

        repository.upsert(profile(1).toTrafficConfigRecord().copy(rawDocument = document))

        assertEquals(!sniffing, storage.stored.profiles.first().androidSettings.enableSniffing)
    }

    @Test
    fun anUnchangedRecordLeavesTheProfileAsItWas() = runTest {
        repository.upsert(profile(3).toTrafficConfigRecord())

        assertEquals(initial, storage.stored)
    }

    @Test
    fun aNewProfileIsAddedAtTheEndWithAndroidSettingsAndIsNotSelected() = runTest {
        repository.upsert(TrafficConfigRecord(12, "New", "[General]\nloglevel = debug\n"))

        assertEquals(listOf(1, 2, 3, 12), storage.stored.profiles.map { it.id })
        assertEquals(
            newAndroidTrafficConfig(12, "New", "[General]\nloglevel = debug\n")
                .withSkipiSettingsReadFromRawConfig()
                .withSkipiSettingsInRawConfig(),
            storage.stored.profiles.last(),
        )
        assertEquals(2, storage.stored.activeId)
        assertEquals(13, storage.stored.nextId)
    }

    @Test
    fun aBlankDocumentGetsTheSettingsSection() = runTest {
        repository.upsert(TrafficConfigRecord(12, "Empty", ""))

        assertTrue(storage.stored.profiles.last().rawConfig.isNotBlank())
    }

    @Test
    fun aDisabledOrUnnumberedProfileIsRejected() = runTest {
        listOf(
            TrafficConfigRecord(12, "Disabled", "text", enabled = false),
            TrafficConfigRecord(0, "No ID", "text"),
        ).forEach { record ->
            assertFailsWith<IllegalArgumentException> { repository.upsert(record) }
        }
        assertEquals(initial, storage.stored)
        assertEquals(0, reconciled)
    }

    @Test
    fun removingTheActiveProfileSelectsTheFirstRemainingOne() = runTest {
        repository.remove(2)

        assertEquals(listOf(1, 3), storage.stored.profiles.map { it.id })
        assertEquals(1, storage.stored.activeId)
        assertEquals(9, storage.stored.nextId)
        assertEquals(1, reconciled)
    }

    @Test
    fun theLastProfileAndAnUnknownOneStay() = runTest {
        repository.remove(100)
        assertEquals(initial, storage.stored)

        repository.remove(1)
        repository.remove(2)
        repository.remove(3)
        assertEquals(listOf(3), storage.stored.profiles.map { it.id })
    }
}

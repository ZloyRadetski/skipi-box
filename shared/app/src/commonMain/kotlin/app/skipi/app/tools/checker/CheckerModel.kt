// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import features.logs.AppLog
import kotlin.time.TimeSource
import features.tools.reachability.CheckAddress
import features.tools.reachability.CheckerCountry
import features.tools.reachability.CheckerService
import features.tools.reachability.CheckerSettings
import features.tools.reachability.CountryList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How the host checks right now: resolved again for every run, so a reconnect is picked up. */
data class CheckerEnvironment(val probe: ReachabilityProbe, val tunnel: Boolean)

/** The lists the screen shows for the current country. */
data class CheckerListsSnapshot(val services: List<CheckerService>, val country: CountryList)

data class CheckerListUpdateState(val running: Boolean = false, val last: CheckerListUpdate? = null)

/**
 * Everything the checker screen works with, shared by both hosts: the user's settings (kept in [store] next to the
 * downloaded lists), the check of the current connection and the server search. Hosts create one for the whole app.
 */
class CheckerModel(
    private val scope: CoroutineScope,
    private val repository: CheckerListRepository,
    private val store: CheckerListStore,
    private val environment: suspend () -> CheckerEnvironment,
    private val serverProbe: ServerUrlProbe,
    private val connectivityUrl: () -> String,
    /** The ISO code of the country of the direct address, or null when the host cannot tell. */
    private val detectCountry: suspend () -> String?,
) {
    private val mutableSettings = MutableStateFlow(CheckerSettings.decode(store.read(SettingsFile).orEmpty()))
    val settings: StateFlow<CheckerSettings> = mutableSettings.asStateFlow()

    private val mutableLists = MutableStateFlow<CheckerListsSnapshot?>(null)
    val lists: StateFlow<CheckerListsSnapshot?> = mutableLists.asStateFlow()

    private val mutableListUpdate = MutableStateFlow(CheckerListUpdateState())
    val listUpdate: StateFlow<CheckerListUpdateState> = mutableListUpdate.asStateFlow()

    val check = ConnectionCheckController(scope) { onProgress ->
        // From the start: finding the country and reading the lists count too.
        val started = TimeSource.Monotonic.markNow()
        val country = resolveCountry()
        val countryList = repository.country(country)
        val serviceList = repository.services()
        mutableLists.value = CheckerListsSnapshot(serviceList.services, countryList)
        val (probe, tunnel) = environment()
        val plan = ConnectionCheckPlan.of(countryList, serviceList, settings.value, tunnel)
        val timings = mutableListOf<ProbeTiming>()
        ConnectionCheckRunner(probe).run(plan, onProgress, timings::add).also {
            AppLog.info("Checker", checkTimingsSummary(started.elapsedNow().inWholeMilliseconds, timings))
        }
    }

    val search = ServerSearchController(scope) { serverIds, targets, onResult ->
        ServerSearchRunner(serverProbe, connectivityUrl()).run(serverIds, targets, onResult)
    }

    fun updateSettings(transform: (CheckerSettings) -> CheckerSettings) {
        val next = mutableSettings.updateAndGet(transform)
        store.write(SettingsFile, next.encode())
        if (lists.value?.country?.country != next.country && next.country != null) loadLists()
    }

    /** Loads the lists of the chosen (or detected) country for the screen. */
    fun loadLists() {
        scope.launch {
            val country = settings.value.country ?: lists.value?.country?.country ?: Fallback
            mutableLists.value = CheckerListsSnapshot(repository.services().services, repository.country(country))
        }
    }

    fun startCheck() = check.start()

    /** Looks for servers for what the user chose: services by id, anything else as a web address (own or pinned). */
    fun startSearch(serverIds: List<Int>, choiceIds: Set<String>) {
        updateSettings { it.copy(searchServices = choiceIds) }
        scope.launch {
            val services = repository.services().services.filter { it.id in choiceIds }
            val addresses = choiceIds - services.mapTo(hashSetOf()) { it.id }
            val targets = services.map { SearchTarget(it.id, it.name, it.searchAddress) } +
                addresses.mapNotNull { key ->
                    (CheckAddress.parse(key) as? CheckAddress.Web)?.let { SearchTarget(key, it.host, it.url) }
                }
            search.start(serverIds, targets)
        }
    }

    fun updateLists() {
        if (mutableListUpdate.value.running) return
        mutableListUpdate.update { it.copy(running = true) }
        scope.launch {
            val result = try {
                repository.update()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Throwable) {
                CheckerListUpdate(updated = 0, failed = true)
            } finally {
                mutableListUpdate.update { it.copy(running = false) }
            }
            mutableListUpdate.update { it.copy(last = result) }
            loadLists()
        }
    }

    /** The chosen country; the first time, the one of the direct address, kept once known. */
    private suspend fun resolveCountry(): CheckerCountry {
        settings.value.country?.let { return it }
        val detected = runCatching { CheckerCountry.fromIsoCode(detectCountry()) }.getOrNull()
        if (detected != null) updateSettings { it.copy(country = detected) }
        return detected ?: Fallback
    }

    companion object {
        const val SettingsFile = "settings.json"

        /** The lists to use when the country cannot be told. */
        val Fallback = CheckerCountry.Russia

        /** A server can only be asked whether a web address answers through it. */
        fun searchable(address: CheckAddress): Boolean = address is CheckAddress.Web
    }
}

private inline fun <T> MutableStateFlow<T>.updateAndGet(transform: (T) -> T): T {
    while (true) {
        val prev = value
        val next = transform(prev)
        if (compareAndSet(prev, next)) return next
    }
}

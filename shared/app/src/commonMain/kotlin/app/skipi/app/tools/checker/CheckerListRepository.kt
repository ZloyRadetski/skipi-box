// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import app.skipi.app.tools.DiagnosticsHttpClient
import features.tools.reachability.CheckerCountry
import features.tools.reachability.CheckerList
import features.tools.reachability.CheckerLists
import features.tools.reachability.CountryList
import features.tools.reachability.ServiceList

/** Where a host keeps downloaded list files, by file name. */
interface CheckerListStore {
    fun read(name: String): String?
    fun write(name: String, text: String)
}

data class CheckerListUpdate(val updated: Int, val failed: Boolean)

/**
 * The checker's lists: the copy shipped with the app, replaced by a saved download whose version is higher. Updates
 * come from the `checker-lists` folder of the repository's main branch.
 */
class CheckerListRepository(
    private val bundled: suspend (name: String) -> String,
    private val store: CheckerListStore,
    private val http: DiagnosticsHttpClient,
) {
    suspend fun services(): ServiceList = load(CheckerLists.ServicesFile, CheckerLists::parseServices)

    suspend fun country(country: CheckerCountry): CountryList = load(CheckerLists.countryFile(country), CheckerLists::parseCountry)

    /** Downloads every file; one that does not read, or is not newer, is left alone. */
    suspend fun update(): CheckerListUpdate {
        var updated = 0
        var failed = false
        suspend fun <T : CheckerList> fetch(name: String, parse: (String) -> T?) {
            val text = http.getText(BaseUrl + name, accept = "application/json, text/plain, */*")
            val candidate = text?.let(parse)
            if (candidate == null) {
                failed = true
                return
            }
            if (candidate.version > load(name, parse).version) {
                store.write(name, text)
                updated++
            }
        }
        fetch(CheckerLists.ServicesFile, CheckerLists::parseServices)
        for (country in CheckerCountry.entries) fetch(CheckerLists.countryFile(country), CheckerLists::parseCountry)
        return CheckerListUpdate(updated, failed)
    }

    private suspend fun <T : CheckerList> load(name: String, parse: (String) -> T?): T {
        val shipped = parse(bundled(name)) ?: error("The shipped checker list $name does not read")
        return CheckerLists.newer(shipped, store.read(name)?.let(parse))
    }

    companion object {
        const val BaseUrl = "https://raw.githubusercontent.com/ZloyRadetski/skipi-box/main/checker-lists/"
    }
}

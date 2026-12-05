// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerSearchRunnerTest {
    private val gemini = SearchTarget(id = "gemini", title = "Gemini", url = "https://gemini.google.com/")
    private val chatGpt = SearchTarget(id = "chatgpt", title = "ChatGPT", url = "https://chatgpt.com/")
    private val alive = "https://alive.test/generate_204"

    /** Server 1 opens everything, 2 only ChatGPT, 3 nothing at all. */
    private val probe = ServerUrlProbe { serverId, url ->
        when (serverId) {
            1 -> if (url == alive) 90 else 120
            2 -> if (url == gemini.url) null else 60
            else -> null
        }
    }

    @Test
    fun eachServerFitsMissesOrDoesNotAnswer() = runTest {
        val results = mutableListOf<ServerSearchResult>()
        ServerSearchRunner(probe, connectivityUrl = alive).run(listOf(1, 2, 3), listOf(gemini, chatGpt)) { results += it }

        assertEquals(
            listOf(
                ServerSearchResult(1, SearchOutcome.Fits(90)),
                ServerSearchResult(2, SearchOutcome.Misses(listOf("gemini"))),
                ServerSearchResult(3, SearchOutcome.NoAnswer),
            ),
            results.sortedBy { it.serverId },
        )
    }

    @Test
    fun aServerThatDoesNotAnswerIsNotAskedAboutTheServices() = runTest {
        val asked = mutableListOf<Pair<Int, String>>()
        val recording = ServerUrlProbe { serverId, url ->
            asked += serverId to url
            null
        }
        ServerSearchRunner(recording, connectivityUrl = alive).run(listOf(3), listOf(gemini, chatGpt)) { }
        assertEquals(listOf(3 to alive), asked)
    }

    @Test
    fun theFitsComeOrderedByDelay() {
        val results = listOf(
            ServerSearchResult(5, SearchOutcome.Fits(300)),
            ServerSearchResult(6, SearchOutcome.NoAnswer),
            ServerSearchResult(7, SearchOutcome.Fits(80)),
            ServerSearchResult(8, SearchOutcome.Misses(listOf("gemini"))),
        )
        val groups = ServerSearchGroups.of(results)
        assertEquals(listOf(7, 5), groups.fits.map { it.serverId })
        assertEquals(listOf(8), groups.misses.map { it.serverId })
        assertEquals(listOf(6), groups.silent.map { it.serverId })
    }
}

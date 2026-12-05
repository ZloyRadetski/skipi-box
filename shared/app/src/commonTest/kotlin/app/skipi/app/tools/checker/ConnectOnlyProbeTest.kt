// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import features.tools.reachability.CheckAddress
import features.tools.reachability.ProbeResult
import features.tools.reachability.ProbeStage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ConnectOnlyProbeTest {
    @Test
    fun aConnectIsAllItCanTell() = runTest {
        val dialled = mutableListOf<Pair<String, Int>>()
        val probe = ConnectOnlyProbe { host, port -> dialled += host to port; if (host == "open.example") 30 else null }

        assertEquals(ProbeResult.Connected(30), probe.probe(CheckAddress.Web("https://open.example/"), ProbePath.Direct))
        assertEquals(ProbeResult.Failed(ProbeStage.Connect), probe.probe(CheckAddress.Socket("1.2.3.4", 53), ProbePath.Direct))
        assertEquals(listOf("open.example" to 443, "1.2.3.4" to 53), dialled)
    }
}

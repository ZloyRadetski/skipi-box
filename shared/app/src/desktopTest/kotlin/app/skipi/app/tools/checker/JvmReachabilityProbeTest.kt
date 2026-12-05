// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.tools.checker

import app.skipi.app.tools.DiagnosticsRoute
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import features.tools.reachability.CheckAddress
import features.tools.reachability.ProbeResult
import features.tools.reachability.ProbeStage
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class JvmReachabilityProbeTest {
    private val closeables = mutableListOf<AutoCloseable>()

    @AfterTest
    fun tearDown() {
        closeables.forEach { runCatching { it.close() } }
    }

    private fun httpServer(handler: (HttpExchange) -> Unit): HttpServer =
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).also { server ->
            server.createContext("/") { exchange -> handler(exchange); exchange.close() }
            server.start()
            closeables += AutoCloseable { server.stop(0) }
        }

    private fun HttpServer.address(path: String = "/") = CheckAddress.Web("http://127.0.0.1:${address.port}$path")

    private val direct = JvmReachabilityProbe(routes = { JvmProbeRoute(DiagnosticsRoute.Direct) }, timeoutMillis = 2_000)

    private fun HttpExchange.reply(status: Int, body: String) {
        val bytes = body.toByteArray()
        sendResponseHeaders(status, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    @Test
    fun anAnswerKeepsItsStatusAndTheStartOfItsBody() = runBlocking {
        val server = httpServer { it.reply(200, "hello " + "x".repeat(20_000)) }
        val result = assertIs<ProbeResult.Answered>(direct.probe(server.address(), ProbePath.Direct))
        assertEquals(200, result.status)
        assertTrue(result.body.startsWith("hello"))
        assertTrue(result.body.length <= 4096)
    }

    @Test
    fun aRefusalIsReadFromTheErrorBody() = runBlocking {
        val server = httpServer { it.reply(403, """{"error":"unsupported_country"}""") }
        val result = assertIs<ProbeResult.Answered>(direct.probe(server.address(), ProbePath.Direct))
        assertEquals(403, result.status)
        assertTrue("unsupported_country" in result.body)
    }

    @Test
    fun aRedirectIsNotFollowedAndItsTargetCountsAsText() = runBlocking {
        val server = httpServer {
            it.responseHeaders.add("Location", "https://claude.ai/app-unavailable-in-region")
            it.sendResponseHeaders(302, -1)
        }
        val result = assertIs<ProbeResult.Answered>(direct.probe(server.address(), ProbePath.Direct))
        assertEquals(302, result.status)
        assertTrue("app-unavailable-in-region" in result.body)
    }

    @Test
    fun aSocketAddressIsConnectedTo() = runBlocking {
        val listening = ServerSocket(0, 50, InetAddress.getLoopbackAddress()).also { closeables += it }
        assertIs<ProbeResult.Connected>(direct.probe(CheckAddress.Socket("127.0.0.1", listening.localPort), ProbePath.Direct))

        val closed = ServerSocket(0).use { it.localPort }
        assertEquals(ProbeResult.Failed(ProbeStage.Connect), direct.probe(CheckAddress.Socket("127.0.0.1", closed), ProbePath.Direct))
    }

    @Test
    fun aNameThatDoesNotResolveFailsAtDns() = runBlocking {
        assertEquals(ProbeResult.Failed(ProbeStage.Dns), direct.probe(CheckAddress.Web("http://no-such-host.invalid/"), ProbePath.Direct))
    }

    @Test
    fun anAnswerThatNeverComesTimesOut() = runBlocking {
        val server = httpServer { Thread.sleep(3_000) }
        val quick = JvmReachabilityProbe(routes = { JvmProbeRoute(DiagnosticsRoute.Direct) }, timeoutMillis = 300)
        assertEquals(ProbeResult.Failed(ProbeStage.Timeout), quick.probe(server.address("/hang"), ProbePath.Direct))
    }

    @Test
    fun aPathTheHostCannotTakeFailsWithoutFallingBack() = runBlocking {
        val server = httpServer { it.reply(200, "ok") }
        val onlyDirect = JvmReachabilityProbe(routes = { path -> if (path == ProbePath.Direct) JvmProbeRoute(DiagnosticsRoute.Direct) else null })
        assertEquals(ProbeResult.Failed(ProbeStage.Connect), onlyDirect.probe(server.address(), ProbePath.Tunnel))
    }
}

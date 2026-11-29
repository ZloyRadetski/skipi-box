// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.net.InetAddress
import java.net.ServerSocket
import java.time.Duration
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertTrue

/** REQ-14: RFC 1929 carries each credential's length in one byte; a longer one cannot be sent. */
class DesktopSocksCredentialLengthTest {
    @Test
    fun aUserNameLongerThan255BytesIsRefused() = assertRefused(username = "u".repeat(256), password = "secret")

    @Test
    fun aPasswordLongerThan255BytesIsRefused() = assertRefused(username = "alice", password = "p".repeat(300))

    @Test
    fun theLimitCountsUtf8BytesNotCharacters() = assertRefused(username = "ы".repeat(130), password = "secret")

    /** The server accepts whatever it is sent, so only the client can notice that the login does not fit. */
    private fun assertRefused(username: String, password: String) {
        ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).use { server ->
            thread(isDaemon = true) {
                while (!server.isClosed) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) {
                        runCatching {
                            socket.use {
                                val input = it.getInputStream()
                                val output = it.getOutputStream()
                                input.readNBytes(4)
                                output.write(byteArrayOf(5, 2))
                                output.flush()
                                input.readNBytes(2)
                                output.write(byteArrayOf(1, 0))
                                output.flush()
                                it.shutdownOutput()
                                input.readAllBytes()
                            }
                        }
                    }
                }
            }

            val result = DesktopLocalProxyReadiness().awaitSocksEndpoint(
                port = server.localPort,
                username = username,
                password = password,
                timeout = Duration.ofSeconds(1),
                coreState = { DesktopCoreState(isRunning = true) },
            )

            assertTrue(result.isFailure, "a login that does not fit RFC 1929 was reported as accepted")
        }
    }
}

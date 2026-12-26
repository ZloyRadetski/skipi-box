// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

/** The new copy waits for [processId] to end (see main) and, with [connect], brings the VPN back. */
internal fun desktopRestartCommand(launcher: String, processId: Long, connect: Boolean): List<String> =
    listOf(launcher, WaitForPidOption, processId.toString()) + if (connect) listOf(ConnectAfterRestartOption) else emptyList()

/**
 * Ends this process and starts the application again. The tunnel is stopped first: stopping can take a while or fail,
 * and a copy already waiting would then hand its start over to this instance. A copy that did not start leaves the
 * application running, connected as before.
 */
internal suspend fun restartDesktopApplication(
    launcher: Result<String>,
    processId: Long,
    connected: Boolean,
    stopTunnel: suspend () -> Result<Unit>,
    start: suspend (List<String>) -> Result<Unit>,
    exit: () -> Unit,
    reconnect: () -> Unit,
): Result<Unit> {
    val command = launcher.map { desktopRestartCommand(it, processId, connected) }
        .getOrElse { return Result.failure(it) }
    stopTunnel().onFailure { return Result.failure(it) }
    return start(command)
        .onSuccess { exit() }
        .onFailure { if (connected) reconnect() }
}

/** Starts [command] on its own: nobody reads its output, and an undrained pipe would stall it once the buffer fills. */
internal fun startDetachedProcess(command: List<String>): Result<Unit> = runCatching<Unit> {
    ProcessBuilder(command)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
}

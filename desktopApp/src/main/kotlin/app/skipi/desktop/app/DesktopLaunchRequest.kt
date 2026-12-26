// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import features.config.DeepLinkGate
import features.config.SkipiDeepLink
import features.config.gate

/** What one start of the executable asks for: a hidden start and/or skipi:// links to run. */
internal data class DesktopLaunchRequest(
    val hidden: Boolean,
    val links: List<String>,
    /** The instance that started this one elevated and is about to exit; the claim waits for it. */
    val waitForPid: Long? = null,
    /** The instance this one replaces was connected (see DesktopRestart.kt), so this one connects too. */
    val connect: Boolean = false,
)

internal const val WaitForPidOption = "--wait-for-pid"

/** Not a skipi:// link: those are refused while external control is off. */
internal const val ConnectAfterRestartOption = "--connect-after-restart"

private val ShortLinkOptions = mapOf(
    "--toggle" to "skipi://toggle",
    "--connect" to "skipi://connect",
    "--disconnect" to "skipi://disconnect",
)

/**
 * `SKIPI skipi://toggle` is how a browser or xdg-open hands a link over; `--toggle`, `--connect`
 * and `--disconnect` are the same control links for keyboard shortcuts.
 */
internal fun parseDesktopLaunchArgs(args: List<String>): DesktopLaunchRequest = DesktopLaunchRequest(
    hidden = "--hidden" in args,
    links = args.mapNotNull { argument ->
        ShortLinkOptions[argument] ?: argument.takeIf { it.startsWith("skipi://", ignoreCase = true) }
    },
    waitForPid = args.indexOf(WaitForPidOption).takeIf { it >= 0 }?.let { args.getOrNull(it + 1)?.toLongOrNull() },
    connect = ConnectAfterRestartOption in args,
)

/**
 * A skipi:// link reaches SKIPI from any web page or mail, so one that starts or stops the tunnel, or quits the
 * app, is honoured only when the user turned external control on (a keyboard shortcut needs it too). Opening the
 * window changes nothing; links that add something are approved on screen.
 */
internal fun desktopLinkAllowed(link: SkipiDeepLink, externalControl: Boolean): Boolean =
    link.gate() != DeepLinkGate.NeedsAutomationEnabled || externalControl

internal enum class DesktopTunnelCommand { Start, Stop, None }

/** Android's skipi://connect, disconnect and toggle: connect and disconnect leave a matching state alone. */
internal fun desktopTunnelCommandFor(link: SkipiDeepLink, running: Boolean): DesktopTunnelCommand = when (link) {
    SkipiDeepLink.Connect -> if (running) DesktopTunnelCommand.None else DesktopTunnelCommand.Start
    SkipiDeepLink.Disconnect -> if (running) DesktopTunnelCommand.Stop else DesktopTunnelCommand.None
    SkipiDeepLink.Toggle -> if (running) DesktopTunnelCommand.Stop else DesktopTunnelCommand.Start
    else -> DesktopTunnelCommand.None
}

internal enum class DesktopLinkOutcome { Connected, Disconnected, ConnectFailed, DisconnectFailed }

/** What a control link's notification says: the state after the link ran, and whether it failed. */
internal fun desktopLinkOutcome(command: DesktopTunnelCommand, runningAfter: Boolean): DesktopLinkOutcome = when (command) {
    DesktopTunnelCommand.Start -> if (runningAfter) DesktopLinkOutcome.Connected else DesktopLinkOutcome.ConnectFailed
    DesktopTunnelCommand.Stop -> if (runningAfter) DesktopLinkOutcome.DisconnectFailed else DesktopLinkOutcome.Disconnected
    DesktopTunnelCommand.None -> if (runningAfter) DesktopLinkOutcome.Connected else DesktopLinkOutcome.Disconnected
}

internal data class DesktopNotificationText(val title: String, val body: String)

/** "SKIPI" as the title and the VPN status as the text, with the reason when it failed. */
internal fun desktopLinkNotificationText(status: String, failureReason: String): DesktopNotificationText =
    DesktopNotificationText(
        title = "SKIPI",
        body = if (failureReason.isBlank()) status else "$status: ${failureReason.trim()}",
    )

/**
 * The arguments without what an earlier relaunch added: a relaunch names only its own pid, and does not repeat a
 * connect the user may have undone since.
 */
internal fun List<String>.withoutRelaunchOptions(): List<String> {
    val index = indexOf(WaitForPidOption)
    return filterIndexed { i, argument ->
        argument != ConnectAfterRestartOption && (index < 0 || (i != index && i != index + 1))
    }
}

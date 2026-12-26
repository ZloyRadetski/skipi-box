// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

/** The login entry names the launcher of the last registration; a moved AppImage leaves it pointing at nothing. */
internal fun healAutostartAtStart(settings: DesktopAppSettings?) {
    if (settings?.launchOnLogin != true) return
    val launcher = resolveAutostartLauncher(ProcessHandle.current().info().command().orElse(null)).getOrNull() ?: return
    Thread {
        healAutostart(desktopAutostartFor(), launchOnLogin = true, launcher = launcher)
            .onFailure { error -> DesktopLogger.warn("Autostart", "The login entry could not be refreshed", error) }
    }.apply { isDaemon = true }.start()
}

/** Run by the instance that stays up, off the start-up path: the system tools take a moment. */
internal fun registerUrlSchemeAtStart() {
    val scheme = desktopUrlSchemeFor() ?: return
    val launcher = resolveAutostartLauncher(ProcessHandle.current().info().command().orElse(null)).getOrNull() ?: return
    Thread {
        scheme.register(launcher)
            .onFailure { error -> DesktopLogger.warn("Links", "skipi:// links could not be registered", error) }
    }.apply { isDaemon = true }.start()
}

/**
 * An elevated copy with TUN mode on and start at login wanted replaces the login entry with a logon
 * task that has the highest rights, so the next login starts elevated without a UAC prompt.
 */
internal fun moveAutostartToElevatedTask(settings: DesktopAppSettings?, elevated: Boolean) {
    if (!isWindowsHost()) return
    if (settings == null) return
    if (!shouldRegisterElevatedAutostart(settings.launchOnLogin, settings.enableTunMode, elevated)) return
    val launcher = resolveAutostartLauncher(ProcessHandle.current().info().command().orElse(null)).getOrNull() ?: return
    Thread {
        desktopAutostartFor().apply(enabled = true, launcher = launcher)
            .onFailure { error -> DesktopLogger.warn("Autostart", "The elevated logon task could not be registered", error) }
    }.apply { isDaemon = true }.start()
}

/**
 * TUN mode saved as on needs administrator rights on Windows, and a start from the login entry has
 * none. Hands over to an elevated copy (one UAC prompt) and reports true when it is on its way. A
 * declined prompt leaves the setting alone: the app runs on, and Connect says why TUN cannot start.
 */
internal fun relaunchElevatedForSavedTunMode(
    args: List<String>,
    launch: DesktopLaunchRequest,
    settings: DesktopAppSettings?,
    elevated: Boolean,
): Boolean {
    if (!isWindowsHost()) return false
    val tunModeEnabled = settings?.enableTunMode == true
    if (!tunModeEnabled || !shouldRelaunchElevatedAtStart(tunModeEnabled, !elevated, launch.waitForPid != null)) return false
    val launcher = ProcessHandle.current().info().command().orElse(null) ?: return false
    // The elevated copy waits for this process to exit before it claims the single-instance channel.
    val arguments = args.withoutRelaunchOptions() + listOf(WaitForPidOption, ProcessHandle.current().pid().toString())
    return relaunchElevated(launcher, arguments, exitDelaySeconds = 0)
        .onFailure { error -> DesktopLogger.warn("Instance", "TUN mode needs administrator rights and the prompt was declined", error) }
        .isSuccess
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import kotlinx.coroutines.delay

/** How long the person must have left the window alone (no resizing, no input) before a collection may run. */
internal const val NativeSettleQuietMillis = 3_000L

/** How much the process must have grown since the last collection for another one to be worth it. */
internal const val NativeSettleGrowthBytes = 32L * 1_024L * 1_024L

/**
 * How much the process may grow while the person keeps the window busy. Beyond it one collection runs without waiting for
 * a pause: its short stop costs less than memory that grows for as long as the mouse moves.
 */
internal const val NativeSettleBusyGrowthBytes = 128L * 1_024L * 1_024L

/** The least time between two collections. */
internal const val NativeSettleMinGapMillis = 20_000L

/** The least time between two collections while the person keeps the window busy. */
internal const val NativeSettleBusyMinGapMillis = 5_000L

internal data class NativeMemoryActivity(
    /** The process's private bytes now. */
    val privateBytes: Long,
    /** The private bytes right after the last collection (or at the start). */
    val baselineBytes: Long,
    val quietForMillis: Long,
    val sinceLastSettleMillis: Long,
)

/**
 * Skia's pictures, images and surfaces live in native memory and are freed only when the collector finds their small
 * Java wrappers dead. Drawing (resizing above all, also switching pages) makes many of them while the Java heap hardly
 * grows, so the heap trim ([runDesktopHeapTrim]) never saw a reason to collect: after a few seconds of resizing the
 * process kept ~90 MB that one collection gave back. When the process has grown a lot and the person has paused, one
 * full collection runs; its 35-115 ms pause then falls where nobody is moving anything. Growth past
 * [NativeSettleBusyGrowthBytes] does not wait for a pause: input may never stop, and the memory had no bound.
 */
internal fun shouldSettleNativeMemory(activity: NativeMemoryActivity): Boolean {
    val growth = activity.privateBytes - activity.baselineBytes
    if (growth >= NativeSettleBusyGrowthBytes) return activity.sinceLastSettleMillis >= NativeSettleBusyMinGapMillis
    return growth >= NativeSettleGrowthBytes &&
        activity.quietForMillis >= NativeSettleQuietMillis &&
        activity.sinceLastSettleMillis >= NativeSettleMinGapMillis
}

/**
 * Watches the private bytes ([readPrivateBytes], null where the system gives none) and collects per
 * [shouldSettleNativeMemory]. The native memory is freed by the cleaner thread after the collection, so on the next poll
 * [release] hands it back to the system and the new baseline is read, not right after the collection.
 *
 * A hidden window ([isHidden]) draws nothing, so after one last collection there is nothing left to watch: the loop
 * sleeps in [awaitShown] instead of waking every second.
 */
internal suspend fun runDesktopNativeMemorySettle(
    readPrivateBytes: () -> Long?,
    lastInputAtMillis: () -> Long,
    settle: () -> Unit = System::gc,
    release: suspend () -> Unit = {},
    nowMillis: () -> Long = System::currentTimeMillis,
    pollMillis: Long = 1_000L,
    isHidden: () -> Boolean = { false },
    awaitShown: suspend () -> Unit = {},
) {
    var baseline: Long? = null
    var lastSettleAt: Long? = null
    var baselinePending = false
    var settledWhileHidden = false
    while (true) {
        delay(pollMillis)
        if (baselinePending) release()
        val private = readPrivateBytes() ?: continue
        val now = nowMillis()
        val hidden = isHidden()
        if (!hidden) settledWhileHidden = false
        if (baseline == null || baselinePending) {
            baseline = private
            baselinePending = false
            continue
        }
        if (settledWhileHidden) {
            awaitShown()
            settledWhileHidden = false
            continue
        }
        // Freed memory lowers the baseline too, so growth is always counted from the lowest point since.
        if (private < baseline) baseline = private
        val activity = NativeMemoryActivity(
            privateBytes = private,
            baselineBytes = baseline,
            quietForMillis = now - lastInputAtMillis(),
            sinceLastSettleMillis = lastSettleAt?.let { now - it } ?: Long.MAX_VALUE,
        )
        if (shouldSettleNativeMemory(activity) || (hidden && activity.quietForMillis >= NativeSettleQuietMillis)) {
            settle()
            lastSettleAt = now
            baselinePending = true
            settledWhileHidden = hidden
        }
    }
}

private val mallocTrim: MethodHandle? by lazy {
    if (desktopOsOf(System.getProperty("os.name").orEmpty()) != DesktopOs.Linux) return@lazy null
    runCatching {
        val linker = Linker.nativeLinker()
        linker.defaultLookup().find("malloc_trim").orElse(null)?.let { trim ->
            linker.downcallHandle(trim, FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG))
        }
    }.getOrNull()
}

/**
 * Linux: hands the free pages of the native heap back to the system. glibc keeps them resident otherwise, up to a minute
 * here (-XX:TrimNativeHeapInterval): a collection left 36 MB in use and 399 MB resident. False where there is no such call.
 */
internal fun releaseFreeNativeMemory(): Boolean {
    val trim = mallocTrim ?: return false
    return runCatching { trim.invokeWithArguments(0L) }.isSuccess
}

/** Whether decorations may move: only in a window that is shown, not minimized, focused, and allowed to animate. */
internal fun desktopDecorativeMotion(shown: Boolean, minimized: Boolean, focused: Boolean, systemAnimations: Boolean): Boolean =
    shown && !minimized && focused && systemAnimations

private class WindowsProcessMemory(private val currentProcess: MethodHandle, private val query: MethodHandle) {
    fun privateBytes(): Long = Arena.ofConfined().use { arena ->
        // PROCESS_MEMORY_COUNTERS_EX: two DWORDs, then nine SIZE_T counters (80 bytes); PrivateUsage is the last.
        val counters = arena.allocate(80)
        counters.set(ValueLayout.JAVA_INT, 0, 80)
        val ok = query.invokeWithArguments(currentProcess.invokeWithArguments(), counters, 80) as Int
        check(ok != 0) { "K32GetProcessMemoryInfo failed" }
        counters.get(ValueLayout.JAVA_LONG, 72)
    }
}

private val windowsProcessMemory: WindowsProcessMemory? by lazy {
    if (!System.getProperty("os.name").orEmpty().contains("windows", ignoreCase = true)) return@lazy null
    runCatching {
        val linker = Linker.nativeLinker()
        val kernel32 = SymbolLookup.libraryLookup("kernel32", Arena.global())
        WindowsProcessMemory(
            currentProcess = linker.downcallHandle(kernel32.findOrThrow("GetCurrentProcess"), FunctionDescriptor.of(ValueLayout.ADDRESS)),
            query = linker.downcallHandle(
                kernel32.findOrThrow("K32GetProcessMemoryInfo"),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
            ),
        )
    }.getOrNull()
}

/**
 * Linux: the anonymous memory of /proc/self/status (RssAnon, plus what of it went to swap): what the native heap and
 * Skia take, without the files mapped in. Null when the kernel does not report it.
 */
internal fun linuxPrivateBytes(status: String): Long? {
    fun kilobytes(field: String): Long? = status.lineSequence()
        .firstOrNull { it.startsWith("$field:") }
        ?.substringAfter(':')?.trim()?.substringBefore(' ')?.toLongOrNull()
    val anonymous = kilobytes("RssAnon") ?: return null
    return (anonymous + (kilobytes("VmSwap") ?: 0L)) * 1_024L
}

/** macOS: proc_pid_rusage's phys_footprint, the number Activity Monitor shows as the app's memory. */
private val macPhysicalFootprint: (() -> Long)? by lazy {
    runCatching {
        val linker = Linker.nativeLinker()
        val rusage = linker.downcallHandle(
            linker.defaultLookup().findOrThrow("proc_pid_rusage"),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
        )
        val pid = ProcessHandle.current().pid().toInt()
        val read: () -> Long = {
            Arena.ofConfined().use { arena ->
                // RUSAGE_INFO_V2 (flavor 2); phys_footprint follows a 16-byte uuid and seven 64-bit counters. The buffer is
                // larger than the structure.
                val info = arena.allocate(256)
                val ok = rusage.invokeWithArguments(pid, 2, info) as Int
                check(ok == 0) { "proc_pid_rusage failed" }
                info.get(ValueLayout.JAVA_LONG, 72)
            }
        }
        read
    }.getOrNull()
}

/**
 * This process's own memory, what the system's task manager follows: private bytes on Windows, anonymous resident
 * memory on Linux, the physical footprint on macOS. Null where it cannot be read.
 */
internal fun desktopPrivateBytes(): Long? = when (desktopOsOf(System.getProperty("os.name").orEmpty())) {
    DesktopOs.Windows -> windowsProcessMemory?.let { memory -> runCatching { memory.privateBytes() }.getOrNull() }
    DesktopOs.Linux -> runCatching { linuxPrivateBytes(java.io.File("/proc/self/status").readText()) }.getOrNull()
    DesktopOs.Mac -> macPhysicalFootprint?.let { read -> runCatching(read).getOrNull() }
}

/** GNOME's answer to `gsettings get org.gnome.desktop.interface enable-animations`; null when it gave none. */
internal fun gnomeAnimationsEnabled(answer: String): Boolean? = when (answer.trim()) {
    "true" -> true
    "false" -> false
    else -> null
}

/** macOS's answer to `defaults read com.apple.universalaccess reduceMotion` (1 = reduce); null when it gave none. */
internal fun macAnimationsEnabled(answer: String): Boolean? = when (answer.trim()) {
    "1" -> false
    "0" -> true
    else -> null
}

/** Runs a short query command and returns what it printed, or null when it is missing, fails or hangs. */
private fun commandAnswer(vararg command: String): String? = runCatching {
    val process = ProcessBuilder(*command).redirectErrorStream(true).start()
    if (!process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return null
    }
    process.inputStream.bufferedReader().readText().takeIf { process.exitValue() == 0 }
}.getOrNull()

private val windowsClientAreaAnimation: MethodHandle? by lazy {
    if (!System.getProperty("os.name").orEmpty().contains("windows", ignoreCase = true)) return@lazy null
    runCatching {
        Linker.nativeLinker().downcallHandle(
            SymbolLookup.libraryLookup("user32", Arena.global()).findOrThrow("SystemParametersInfoW"),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
        )
    }.getOrNull()
}

/**
 * Whether the system lets apps animate: Windows' Animation effects (SPI_GETCLIENTAREAANIMATION), GNOME's
 * enable-animations, macOS's Reduce motion. Anywhere it cannot be read, animations are allowed. Runs a command on
 * Linux and macOS, so it is called off the UI thread.
 */
internal fun desktopSystemAnimationsEnabled(): Boolean = when (desktopOsOf(System.getProperty("os.name").orEmpty())) {
    DesktopOs.Windows -> windowsAnimationsEnabled()
    DesktopOs.Linux -> commandAnswer("gsettings", "get", "org.gnome.desktop.interface", "enable-animations")
        ?.let(::gnomeAnimationsEnabled) ?: true
    DesktopOs.Mac -> commandAnswer("defaults", "read", "com.apple.universalaccess", "reduceMotion")
        ?.let(::macAnimationsEnabled) ?: true
}

private fun windowsAnimationsEnabled(): Boolean {
    val handle = windowsClientAreaAnimation ?: return true
    return runCatching {
        Arena.ofConfined().use { arena ->
            val value = arena.allocate(ValueLayout.JAVA_INT)
            val ok = handle.invokeWithArguments(0x1042, 0, value, 0) as Int
            ok == 0 || value.get(ValueLayout.JAVA_INT, 0) != 0
        }
    }.getOrDefault(true)
}

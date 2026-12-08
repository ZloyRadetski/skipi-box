// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.ValueLayout

/**
 * glibc gives a thread that finds the arenas busy a new one, up to eight per core. The app runs ~40 threads (coroutine
 * workers, D-Bus, Skia, Core), so a running instance had 22 arenas holding 125 MB, much of it free space scattered
 * between live blocks that no trim can give back. Windows has one process heap and no such growth. Two arenas kept
 * the shown window's start ~40 MB smaller (279 -> 240 MB resident).
 */
internal const val DesktopMallocArenaLimit = 2

/** The arena limit to set at the start: Linux only, and not when the person set MALLOC_ARENA_MAX themselves. */
internal fun mallocArenaLimitAtStart(os: DesktopOs, env: (String) -> String?): Int? {
    if (os != DesktopOs.Linux) return null
    if (!env("MALLOC_ARENA_MAX").isNullOrBlank()) return null
    return DesktopMallocArenaLimit
}

/** glibc's M_ARENA_MAX option of mallopt(). */
private const val MallocOptionArenaMax = -8

/**
 * Caps the arenas through mallopt(). Threads started afterwards share them; the few the JVM started before keep theirs.
 * Best effort: a C library without mallopt (musl) leaves things as they are.
 */
internal fun limitMallocArenasAtStart() {
    val limit = mallocArenaLimitAtStart(desktopOsOf(System.getProperty("os.name").orEmpty()), System::getenv) ?: return
    runCatching {
        val linker = Linker.nativeLinker()
        val mallopt = linker.defaultLookup().find("mallopt").orElse(null) ?: return
        linker.downcallHandle(mallopt, FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT))
            .invokeWithArguments(MallocOptionArenaMax, limit)
    }
}

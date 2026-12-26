// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/**
 * Whether the window is drawn by the graphics card or by the processor. Skiko and Java2D read their renderer
 * once, when the first window is made, so the choice is a small file the app reads at the very start of main()
 * and a change takes effect on the next start. It sits beside the other local data of the machine and not in the
 * app settings: it describes this computer (a weak laptop), and a backup restored on another one must not carry it.
 */
internal const val GRAPHICS_ACCELERATION_FILE = "graphics-acceleration"

internal enum class DesktopOs { Windows, Mac, Linux }

internal fun desktopOsOf(osName: String): DesktopOs {
    val name = osName.lowercase()
    return when {
        "windows" in name -> DesktopOs.Windows
        "mac" in name || "darwin" in name -> DesktopOs.Mac
        else -> DesktopOs.Linux
    }
}

/**
 * What a machine gets before the user chooses: software on every system. Direct3D and the driver it loads cost the
 * most memory of anything in the process: an isolated copy of the Windows app held 276 MB of private working set at
 * the start and 483 MB of private memory after going through the pages, against 205 and 321 MB in software. Metal on
 * macOS and OpenGL on Linux keep their own drawing surfaces and driver memory the same way. The interface is mostly
 * still, so the processor barely feels it. The graphics card is one switch away in the settings.
 */
@Suppress("UNUSED_PARAMETER")
internal fun graphicsAccelerationDefault(os: DesktopOs): Boolean = false

/**
 * The most graphics-card memory Skia keeps for reuse. Its default is 256 MB, and every window size leaves textures
 * behind: a few seconds of resizing kept ~95 MB more mapped into the process (Direct3D, isolated copy), against
 * ~10-50 MB with this. One window's surfaces and layers fit in it.
 */
internal const val DesktopGpuResourceCacheLimit = "16M"

/**
 * The system properties that select the renderer. Accelerated sets no renderer: Skiko and Java2D pick the card's own
 * API (Direct3D, Metal, OpenGL); it only caps Skia's cache of card resources. Software is Skiko's direct software renderer; on Windows Java2D's own Direct3D
 * pipeline goes off too, and so does the background erase: Windows filling the window with the interface colour before
 * every repaint was what flickered. A strip a drag has not painted yet now stays black for a frame, which is accepted.
 */
internal fun graphicsRenderProperties(os: DesktopOs, accelerated: Boolean): Map<String, String> {
    if (accelerated) return mapOf("skiko.gpu.resourceCacheLimit" to DesktopGpuResourceCacheLimit)
    val properties = linkedMapOf("skiko.renderApi" to "SOFTWARE_FAST")
    if (os == DesktopOs.Windows) {
        properties["skiko.rendering.noerasebackground"] = "true"
        properties["sun.java2d.d3d"] = "false"
    }
    return properties
}

/** The folder of the choice file, or null where the machine gives no usable home. */
internal fun graphicsPreferenceDirectory(os: DesktopOs, env: (String) -> String?, home: String?): Path? {
    fun String?.usable() = this?.takeIf { it.isNotBlank() }
    val userHome = home.usable()
    return when (os) {
        DesktopOs.Windows ->
            env("LOCALAPPDATA").usable()?.let { Path.of(it, "SKIPI") }
                ?: userHome?.let { Path.of(it, "AppData", "Local", "SKIPI") }
        DesktopOs.Mac -> userHome?.let { Path.of(it, "Library", "Application Support", "SKIPI") }
        DesktopOs.Linux ->
            env("XDG_CONFIG_HOME").usable()?.let { Path.of(it, "skipi") }
                ?: userHome?.let { Path.of(it, ".config", "skipi") }
    }
}

/** The stored choice; a missing folder, file or an unreadable value means the machine's default. */
internal fun readGraphicsAcceleration(directory: Path?, os: DesktopOs): Boolean {
    val fallback = graphicsAccelerationDefault(os)
    if (directory == null) return fallback
    val text = runCatching { Files.readString(directory.resolve(GRAPHICS_ACCELERATION_FILE)) }.getOrNull() ?: return fallback
    return when (text.trim().lowercase()) {
        "on" -> true
        "off" -> false
        else -> fallback
    }
}

/** Stores the choice, making the folder when it is not there yet. A failure must never block the app. */
internal fun writeGraphicsAcceleration(directory: Path, accelerated: Boolean): Result<Unit> = runCatching {
    Files.createDirectories(directory)
    Files.writeString(directory.resolve(GRAPHICS_ACCELERATION_FILE), if (accelerated) "on" else "off")
    Unit
}

/** Sets the renderer properties that nothing set before: the launcher or the user may have chosen one already. */
internal fun applyGraphicsRenderProperties(os: DesktopOs, accelerated: Boolean, properties: Properties) {
    graphicsRenderProperties(os, accelerated).forEach { (key, value) ->
        if (properties.getProperty(key) == null) properties.setProperty(key, value)
    }
}

/** Returns the choice it applied. */
internal fun applyStoredGraphicsAcceleration(os: DesktopOs, directory: Path?, properties: Properties): Boolean =
    readGraphicsAcceleration(directory, os).also { applyGraphicsRenderProperties(os, it, properties) }

/** The choice this process started with; null when it could not be applied. */
internal var graphicsAccelerationAtStart: Boolean? = null
    private set

/** Whether [chosen] still waits for a restart. A choice switched back does not: the window already draws that way. */
internal fun graphicsRestartPending(atStart: Boolean?, chosen: Boolean): Boolean = atStart != null && atStart != chosen

/** The folder of this machine's choice file. */
internal fun currentGraphicsPreferenceDirectory(): Pair<DesktopOs, Path?> {
    val os = desktopOsOf(System.getProperty("os.name").orEmpty())
    return os to graphicsPreferenceDirectory(os, System::getenv, System.getProperty("user.home"))
}

/**
 * Called first in main(), before anything touches AWT or Skiko: reads the choice and sets the renderer.
 * Anything that goes wrong leaves the renderer to the defaults.
 */
internal fun applyGraphicsAccelerationAtStart() {
    runCatching {
        val (os, directory) = currentGraphicsPreferenceDirectory()
        graphicsAccelerationAtStart = applyStoredGraphicsAcceleration(os, directory, System.getProperties())
    }
}

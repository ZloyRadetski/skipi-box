// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.nio.file.Path

internal const val DesktopCoreApiVersion = "1"

/**
 * Small Kotlin-facing representation of the stable C ABI exported by
 * `skipicore.dll` / `libskipicore.so`. Keeping this interface independent from
 * the FFM implementation makes lifecycle behaviour testable without loading a
 * native library.
 */
internal interface DesktopCoreNative : AutoCloseable {
    val apiVersion: String
    val coreVersion: String

    fun initializeAssets(directory: String)

    fun createController(): Long

    fun destroyController(handle: Long)

    fun start(handle: Long, configJson: String, tunFd: Long = 0)

    fun stop(handle: Long)

    fun isRunning(handle: Long): Boolean

    fun queryTrafficStats(handle: Long): String

    fun measureDelay(handle: Long, targetUrl: String): Long

    fun readMemoryStats(): String

    fun forceFreeMemory()

    /**
     * Measures one outbound over its real transport through an isolated Core instance. It needs no
     * session, so it works whether or not the tunnel is running.
     */
    fun measureOutboundDelay(configJson: String, targetUrl: String): Long {
        error("This SKIPI Core library cannot measure an outbound on its own")
    }

    /**
     * Connects to host:port from inside Core and returns the time in milliseconds. Core dials like
     * its own outbound sockets, so with a tunnel up the connect bypasses it, as a latency probe must.
     */
    fun measureTcpDelay(host: String, port: Int, timeoutMillis: Int): Long {
        error("This SKIPI Core library cannot measure a TCP connect")
    }

    /** Applies the link merging settings (Core's JSON); a library without link merging reports that it has none. */
    fun applyMultilink(settingsJson: String) {
        throw UnsupportedOperationException(NoMultilink)
    }

    /** The links and what link merging does with them, as JSON. */
    fun multilinkStatus(): String = throw UnsupportedOperationException(NoMultilink)

    /** Switches the session's in-memory connection log; an older library reports that it has none. */
    fun setConnectionLogEnabled(handle: Long, enabled: Boolean) {
        error("This SKIPI Core library has no connection log")
    }

    /** The connections newer than [afterSeq] as JSON: `{"seq":n,"entries":[...]}`. */
    fun readConnectionLog(handle: Long, afterSeq: Long): String {
        error("This SKIPI Core library has no connection log")
    }

    /**
     * Starts the AmneziaWG runner and its private loopback SOCKS listener. Call it before [start]
     * so Xray can connect to the listener; a library without the runner reports that clearly.
     */
    fun startAmneziaWg(configJson: String, socksPort: Int) {
        error("This SKIPI Core library has no AmneziaWG support")
    }

    /** Stops the AmneziaWG runner; stopping a stopped runner is not an error. */
    fun stopAmneziaWg() = Unit

    /**
     * Starts the whole session from one plan JSON: AmneziaWG, Xray and, when the plan has it, HEV TUN, in that
     * order; a failure stops what was started. [tunFd] is for Xray's own tun and stays 0 here.
     */
    fun startSession(handle: Long, planJson: String, tunFd: Long = 0) {
        error("This SKIPI Core library cannot start a session")
    }

    /** Core's session state: 0 idle, 1 starting, 2 running, 3 stopping. Never waits on a slow start or stop. */
    fun sessionState(handle: Long): Int {
        error("This SKIPI Core library has no session state")
    }

    /** Stops HEV TUN, Xray and AmneziaWG in turn, each bounded; the handle is released even on a timeout. */
    fun stopWithTimeout(handle: Long, timeoutMillis: Long) = stop(handle)

    /** The emergency stop: never waits on a hung start or stop, and works in every state. */
    fun forceStop(handle: Long) = stop(handle)

    /** How many instances had their stop given up on and are not closed yet; non-zero asks for a restart. */
    fun abandonedInstances(): Long = 0

    /** HEV TUN's packet and byte counters as JSON; zeros when none runs (always on Windows). */
    fun queryTunnelStats(handle: Long): String = "{}"
}

/**
 * Java 26 Foreign Function & Memory binding for the in-process SKIPI Core.
 *
 * The application enables `--enable-native-access=ALL-UNNAMED` in Gradle.
 * Every C string returned by the Core is copied and freed in this class, so no
 * caller can accidentally retain Go-allocated memory.
 */
internal class DesktopCoreFfmNative(
    libraryPath: Path,
) : DesktopCoreNative, DesktopTunCore {
    private val linker = Linker.nativeLinker()
    // A Go c-shared library owns runtime threads and TLS for the lifetime of
    // the host process. Unloading it after Stop can crash the JVM, so retain
    // the library in the global arena until JVM shutdown.
    private val libraryArena = Arena.global()
    private val lookup = try {
        SymbolLookup.libraryLookup(libraryPath, libraryArena)
    } catch (error: Throwable) {
        throw IllegalStateException("Unable to load SKIPI Core library at $libraryPath", error)
    }

    private val freeStringFunction = downcall(
        "SkipiCoreDesktopFreeString",
        FunctionDescriptor.ofVoid(ValueLayout.ADDRESS),
    )
    private val apiVersionFunction = downcall(
        "SkipiCoreDesktopApiVersion",
        FunctionDescriptor.of(ValueLayout.ADDRESS),
    )
    private val coreVersionFunction = downcall(
        "SkipiCoreDesktopCoreVersion",
        FunctionDescriptor.of(ValueLayout.ADDRESS),
    )
    private val initializeAssetsFunction = downcall(
        "SkipiCoreDesktopInitializeAssets",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS),
    )
    private val createControllerFunction = downcall(
        "SkipiCoreDesktopCreateController",
        FunctionDescriptor.of(ValueLayout.JAVA_LONG),
    )
    private val destroyControllerFunction = downcall(
        "SkipiCoreDesktopDestroyController",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG),
    )
    private val startFunction = downcall(
        "SkipiCoreDesktopStart",
        FunctionDescriptor.of(
            ValueLayout.ADDRESS,
            ValueLayout.JAVA_LONG,
            ValueLayout.ADDRESS,
            ValueLayout.JAVA_LONG,
        ),
    )
    private val stopFunction = downcall(
        "SkipiCoreDesktopStop",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG),
    )
    private val isRunningFunction = downcall(
        "SkipiCoreDesktopIsRunning",
        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG),
    )
    private val trafficStatsFunction = downcall(
        "SkipiCoreDesktopQueryTrafficStats",
        FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG),
    )
    private val measureDelayFunction = downcall(
        "SkipiCoreDesktopMeasureDelay",
        FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS),
    )
    private val memoryStatsFunction = downcall(
        "SkipiCoreDesktopReadMemoryStats",
        FunctionDescriptor.of(ValueLayout.ADDRESS),
    )
    private val forceFreeMemoryFunction = downcall(
        "SkipiCoreDesktopForceFreeMemory",
        FunctionDescriptor.of(ValueLayout.ADDRESS),
    )
    private val lastErrorFunction = downcall(
        "SkipiCoreDesktopLastError",
        FunctionDescriptor.of(ValueLayout.ADDRESS),
    )

    // Looked up on first use so an older library without these exports still loads.
    private val tunAttachFunction by lazy {
        downcall("SkipiCoreDesktopTunAttach", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS))
    }
    private val systemProxyFunction by lazy {
        downcall(
            "SkipiCoreDesktopSystemProxy",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
        )
    }
    private val measureOutboundDelayFunction by lazy {
        downcall(
            "SkipiCoreDesktopMeasureOutboundDelay",
            FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
        )
    }
    // Looked up on first use: a library from before link merging lacks them, and the app reports that instead.
    private val multilinkApplyFunction by lazy {
        downcallOrNull("SkipiCoreDesktopMultilinkApply", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS))
    }
    private val multilinkStatusFunction by lazy {
        downcallOrNull("SkipiCoreDesktopMultilinkStatus", FunctionDescriptor.of(ValueLayout.ADDRESS))
    }
    private val measureTcpDelayFunction by lazy {
        downcall(
            "SkipiCoreDesktopMeasureTcpDelay",
            FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT),
        )
    }
    private val setConnectionLogEnabledFunction by lazy {
        downcall(
            "SkipiCoreDesktopSetConnectionLogEnabled",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT),
        )
    }
    private val readConnectionLogFunction by lazy {
        downcall(
            "SkipiCoreDesktopReadConnectionLog",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG),
        )
    }
    private val startAmneziaWgFunction by lazy {
        downcall(
            "SkipiCoreDesktopStartAmneziaWg",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT),
        )
    }
    private val stopAmneziaWgFunction by lazy {
        downcall("SkipiCoreDesktopStopAmneziaWg", FunctionDescriptor.of(ValueLayout.ADDRESS))
    }

    // The session exports came with Core 1.0.35; looked up on first use so an older library still loads.
    private val startSessionFunction by lazy {
        downcall(
            "SkipiCoreDesktopStartSession",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG),
        )
    }
    private val sessionStateFunction by lazy {
        downcall("SkipiCoreDesktopSessionState", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG))
    }
    private val stopWithTimeoutFunction by lazy {
        downcall(
            "SkipiCoreDesktopStopWithTimeout",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG),
        )
    }
    private val forceStopFunction by lazy {
        downcall("SkipiCoreDesktopForceStop", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG))
    }
    private val abandonedInstancesFunction by lazy {
        downcall("SkipiCoreDesktopAbandonedInstances", FunctionDescriptor.of(ValueLayout.JAVA_LONG))
    }
    private val tunnelStatsFunction by lazy {
        downcall("SkipiCoreDesktopQueryTunnelStats", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_LONG))
    }

    private val tunProbeFunction by lazy {
        downcall("SkipiCoreDesktopTunProbe", FunctionDescriptor.of(ValueLayout.ADDRESS))
    }
    private val tunPrepareFunction by lazy {
        downcall("SkipiCoreDesktopTunPrepare", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS))
    }
    private val tunOpenFunction by lazy {
        downcall("SkipiCoreDesktopTunOpen", FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS))
    }
    private val notifyFunction by lazy {
        downcall("SkipiCoreDesktopNotify", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS))
    }
    private val tunCloseFunction by lazy {
        downcall("SkipiCoreDesktopTunClose", FunctionDescriptor.of(ValueLayout.ADDRESS))
    }

    @Volatile
    private var closed = false

    override val apiVersion: String
        get() = ownedString("read API version") { invokePointer(apiVersionFunction) }

    override val coreVersion: String
        get() = ownedString("read Core version") { invokePointer(coreVersionFunction) }

    override fun initializeAssets(directory: String) {
        withUtf8(directory) { value ->
            errorResult("initialize assets") {
                invokePointer(initializeAssetsFunction, value)
            }
        }
    }

    override fun createController(): Long {
        checkOpen()
        val handle = invoke(createControllerFunction) as? Long
            ?: error("SKIPI Core returned an invalid controller handle")
        if (handle != 0L) return handle
        throw failure("create controller")
    }

    override fun destroyController(handle: Long) {
        errorResult("destroy controller") {
            invokePointer(destroyControllerFunction, handle)
        }
    }

    override fun start(handle: Long, configJson: String, tunFd: Long) {
        withUtf8(configJson) { config ->
            errorResult("start controller") {
                invokePointer(startFunction, handle, config, tunFd)
            }
        }
    }

    override fun stop(handle: Long) {
        errorResult("stop controller") {
            invokePointer(stopFunction, handle)
        }
    }

    override fun isRunning(handle: Long): Boolean {
        checkOpen()
        return when (val value = invoke(isRunningFunction, handle) as? Int
            ?: error("SKIPI Core returned an invalid running-state result")) {
            0 -> false
            1 -> true
            -1 -> throw failure("read controller state")
            else -> error("SKIPI Core returned unknown running state $value")
        }
    }

    override fun queryTrafficStats(handle: Long): String =
        nullableOwnedString("query traffic statistics") {
            invokePointer(trafficStatsFunction, handle)
        }

    override fun measureDelay(handle: Long, targetUrl: String): Long = withUtf8(targetUrl) { target ->
        checkOpen()
        val delay = invoke(measureDelayFunction, handle, target) as? Long
            ?: error("SKIPI Core returned an invalid delay result")
        if (delay >= 0) delay else throw failure("measure delay")
    }

    override fun readMemoryStats(): String = ownedString("read memory statistics") {
        invokePointer(memoryStatsFunction)
    }

    override fun forceFreeMemory() {
        errorResult("free memory") {
            invokePointer(forceFreeMemoryFunction)
        }
    }

    override fun measureOutboundDelay(configJson: String, targetUrl: String): Long =
        withUtf8(configJson) { config ->
            withUtf8(targetUrl) { target ->
                checkOpen()
                val delay = invoke(measureOutboundDelayFunction, config, target) as? Long
                    ?: error("SKIPI Core returned an invalid outbound delay result")
                if (delay >= 0) delay else throw failure("measure the outbound delay")
            }
        }

    override fun setConnectionLogEnabled(handle: Long, enabled: Boolean) {
        errorResult("switch the connection log") {
            invokePointer(setConnectionLogEnabledFunction, handle, if (enabled) 1 else 0)
        }
    }

    override fun readConnectionLog(handle: Long, afterSeq: Long): String =
        nullableOwnedString("read the connection log") {
            invokePointer(readConnectionLogFunction, handle, afterSeq)
        }

    override fun applyMultilink(settingsJson: String) {
        val function = multilinkApplyFunction ?: throw UnsupportedOperationException(NoMultilink)
        withUtf8(settingsJson) { settings ->
            errorResult("apply the link merging settings") { invokePointer(function, settings) }
        }
    }

    override fun multilinkStatus(): String {
        val function = multilinkStatusFunction ?: throw UnsupportedOperationException(NoMultilink)
        return ownedString("read the link merging status") { invokePointer(function) }
    }

    override fun measureTcpDelay(host: String, port: Int, timeoutMillis: Int): Long =
        withUtf8(host) { target ->
            checkOpen()
            val delay = invoke(measureTcpDelayFunction, target, port, timeoutMillis) as? Long
                ?: error("SKIPI Core returned an invalid TCP delay result")
            if (delay >= 0) delay else throw failure("measure the TCP connect")
        }

    override fun startAmneziaWg(configJson: String, socksPort: Int) {
        withUtf8(configJson) { config ->
            errorResult("start AmneziaWG") { invokePointer(startAmneziaWgFunction, config, socksPort) }
        }
    }

    override fun stopAmneziaWg() {
        errorResult("stop AmneziaWG") { invokePointer(stopAmneziaWgFunction) }
    }

    override fun startSession(handle: Long, planJson: String, tunFd: Long) {
        withUtf8(planJson) { plan ->
            errorResult("start the session") { invokePointer(startSessionFunction, handle, plan, tunFd) }
        }
    }

    override fun sessionState(handle: Long): Int {
        checkOpen()
        val state = invoke(sessionStateFunction, handle) as? Int
            ?: error("SKIPI Core returned an invalid session state result")
        if (state < 0) throw failure("read the session state")
        return state
    }

    override fun stopWithTimeout(handle: Long, timeoutMillis: Long) {
        errorResult("stop the session") { invokePointer(stopWithTimeoutFunction, handle, timeoutMillis) }
    }

    override fun forceStop(handle: Long) {
        errorResult("force stop the session") { invokePointer(forceStopFunction, handle) }
    }

    override fun abandonedInstances(): Long {
        checkOpen()
        return invoke(abandonedInstancesFunction) as? Long
            ?: error("SKIPI Core returned an invalid abandoned-instances result")
    }

    override fun queryTunnelStats(handle: Long): String =
        nullableOwnedString("query tunnel statistics") { invokePointer(tunnelStatsFunction, handle) }

    /** Null when a TUN session can be opened here, otherwise why it cannot. */
    fun tunUnavailableReason(): String? = runCatching {
        val result = invokePointer(tunProbeFunction)
        if (result.address() == 0L) null else readOwnedString(result)
    }.getOrElse { error -> error.message ?: "TUN is not supported by this SKIPI Core library" }

    /** Binds Core's own outbound sockets to the physical interface, before Core starts. */
    override fun prepareTun(interfaceName: String) {
        withUtf8(interfaceName) { name ->
            errorResult("prepare the TUN interface") { invokePointer(tunPrepareFunction, name) }
        }
    }

    /** Brings the TUN interface up and returns the attached tun descriptor. */
    fun openTun(planJson: String): Int = withUtf8(planJson) { plan ->
        checkOpen()
        val fd = invoke(tunOpenFunction, plan) as? Long ?: error("SKIPI Core returned an invalid TUN result")
        if (fd >= 0) fd.toInt() else throw failure("open the TUN interface")
    }

    /** One operation of Core's system proxy; [arguments] and the result are JSON (see skipi-core's desktopbridge). */
    fun systemProxy(operation: String, arguments: String?): String = withUtf8(operation) { op ->
        ownedString("run the system proxy operation $operation") {
            if (arguments == null) {
                invokePointer(systemProxyFunction, op, MemorySegment.NULL)
            } else {
                withUtf8(arguments) { args -> invokePointer(systemProxyFunction, op, args) }
            }
        }
    }

    /** Shows a desktop notification through the session's notification service. */
    fun notify(summary: String, body: String) {
        withUtf8(summary) { title ->
            withUtf8(body) { text ->
                errorResult("show a notification") { invokePointer(notifyFunction, title, text) }
            }
        }
    }

    /** Finishes the TUN setup once the session runs on the interface (the routes on Windows). */
    override fun attachTun(planJson: String) {
        withUtf8(planJson) { plan ->
            errorResult("set up the TUN network") { invokePointer(tunAttachFunction, plan) }
        }
    }

    override fun closeTun() {
        errorResult("close the TUN interface") { invokePointer(tunCloseFunction) }
    }

    override fun close() {
        if (closed) return
        closed = true
        // Do not close libraryArena: unloading a Go c-shared DLL is unsafe.
    }

    private fun downcall(name: String, descriptor: FunctionDescriptor): MethodHandle =
        linker.downcallHandle(lookup.findOrThrow(name), descriptor)

    private fun downcallOrNull(name: String, descriptor: FunctionDescriptor): MethodHandle? =
        lookup.find(name).map { linker.downcallHandle(it, descriptor) }.orElse(null)

    private fun invoke(function: MethodHandle, vararg arguments: Any?): Any? {
        checkOpen()
        return try {
            function.invokeWithArguments(arguments.toList())
        } catch (error: Throwable) {
            throw IllegalStateException("SKIPI Core native call failed", error)
        }
    }

    private fun invokePointer(function: MethodHandle, vararg arguments: Any?): MemorySegment =
        invoke(function, *arguments) as? MemorySegment
            ?: error("SKIPI Core returned an invalid native pointer")

    private fun errorResult(operation: String, block: () -> MemorySegment) {
        val result = block()
        if (result.address() != 0L) throw failure(operation, result)
    }

    private fun ownedString(operation: String, block: () -> MemorySegment): String {
        val result = block()
        if (result.address() == 0L) throw failure(operation)
        return readOwnedString(result)
    }

    private fun nullableOwnedString(operation: String, block: () -> MemorySegment): String {
        val result = block()
        if (result.address() == 0L) throw failure(operation)
        return readOwnedString(result)
    }

    private fun failure(operation: String, explicitError: MemorySegment? = null): IllegalStateException {
        val explicitMessage = explicitError
            ?.takeUnless { it.address() == 0L }
            ?.let(::readOwnedString)
            .orEmpty()
        val detail = explicitMessage.ifBlank {
            // NULL (a cleared or raced error) reads as empty; dereferencing it would take the JVM down.
            runCatching { readOwnedString(invokePointer(lastErrorFunction)) }.getOrDefault("")
        }.ifBlank { "unknown native error" }
        return IllegalStateException("SKIPI Core could not $operation: $detail")
    }

    private fun readOwnedString(value: MemorySegment): String = readOwnedCoreString(value) { owned ->
        // Not through invoke(): a close() racing in would make its checkOpen() throw before the free and leak
        // the string. The library is never unloaded (see close), so freeing after close is safe.
        try {
            freeStringFunction.invokeWithArguments(owned)
        } catch (error: Throwable) {
            throw IllegalStateException("SKIPI Core native call failed", error)
        }
    }

    private fun <T> withUtf8(value: String, block: (MemorySegment) -> T): T {
        checkOpen()
        Arena.ofConfined().use { arena ->
            return block(arena.allocateFrom(value))
        }
    }

    private fun checkOpen() {
        check(!closed) { "SKIPI Core native library is already closed" }
    }
}
internal const val NoMultilink = "This SKIPI Core library has no link merging"

/** Copies a C string Core allocated and frees it. NULL reads as empty and is not freed. */
internal fun readOwnedCoreString(value: MemorySegment, free: (MemorySegment) -> Unit): String {
    if (value.address() == 0L) return ""
    return try {
        value.reinterpret(Long.MAX_VALUE).getString(0)
    } finally {
        free(value)
    }
}

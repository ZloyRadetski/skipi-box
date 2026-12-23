// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.model.ProxyServerCatalog
import app.skipi.app.model.ProxyServerRecord
import app.skipi.app.proxy.deleteProxyServerRecords
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.decodePersistedProxyServer
import features.proxy.server.model.isRemovedPersistedProxyServer
import features.proxy.server.model.encodePersistedProxyServer
import features.subscription.SubscriptionServerRecord
import features.subscription.SubscriptionServerLibrary
import features.subscription.replaceSubscriptionServerGroup
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING

@Serializable
data class DesktopStoredProxyServer(
    val id: Int,
    val serverJson: String,
    /** Null is Manual, -2 is Auto, and positive IDs identify subscription groups. */
    val subscriptionId: Int? = null,
) {
    fun decode(): Result<ProxyServer<*>> = DesktopStoredProxyServerCache.decode(serverJson)
}

/** Bounded access-ordered cache: decoded payloads are immutable, so equal JSON shares one object. */
internal class DesktopDecodeCache<V : Any>(capacity: Int, private val decoder: (String) -> V) {
    @Volatile
    var capacity: Int = capacity
        private set

    private val entries = object : LinkedHashMap<String, Result<V>>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Result<V>>?): Boolean = size > this@DesktopDecodeCache.capacity
    }

    fun get(json: String): V = getResult(json).getOrThrow()

    fun getResult(json: String): Result<V> {
        synchronized(entries) { entries[json] }?.let { return it }
        val decoded = runCatching { decoder(json) }
        synchronized(entries) { entries[json] = decoded }
        return decoded
    }

    /**
     * Makes room for a library of [size] entries. A pass over more entries than the cache holds evicts each one just
     * before it is asked for again, so every pass would decode everything.
     */
    fun reserve(size: Int) {
        synchronized(entries) { if (size > capacity) capacity = size }
    }
}

internal object DesktopStoredProxyServerCache {
    private val cache = DesktopDecodeCache<ProxyServer<*>>(4096) { it.decodePersistedProxyServer() }
    val capacity: Int get() = cache.capacity
    fun reserve(size: Int) = cache.reserve(size)
    fun decode(json: String): Result<ProxyServer<*>> = cache.getResult(json)
}

/** Returns the next allocatable positive ID, or [Int.MAX_VALUE] when allocation is exhausted. */
internal fun nextIdAfter(servers: List<DesktopStoredProxyServer>): Int {
    val maxId = servers.maxOfOrNull(DesktopStoredProxyServer::id) ?: 0
    return if (maxId >= Int.MAX_VALUE) Int.MAX_VALUE else maxOf(1, maxId + 1)
}

@Serializable
data class DesktopServerLibrary(
    val selectedServerId: Int? = null,
    val servers: List<DesktopStoredProxyServer> = emptyList(),
    /** High-water mark; a missing field in older JSON is derived from all stored IDs. */
    val nextServerId: Int = nextIdAfter(servers),
    /** Servers kept at the top of their lists. A refreshed server keeps its ID and so its pin. */
    val pinnedServerIds: Set<Int> = emptySet(),
) {
    init {
        DesktopStoredProxyServerCache.reserve(servers.size)
    }
}

/** Effective high-water mark, including IDs hidden from shared records because their payloads do not decode. */
internal val DesktopServerLibrary.effectiveNextServerId: Int
    get() = maxOf(nextServerId.coerceAtLeast(1), nextIdAfter(servers))

/** User-owned local library. Its server payload format is shared with Android backups/storage. */
object DesktopServerLibraries {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    fun defaultPath(): Path {
        val base = System.getenv("APPDATA")
            ?.takeIf(String::isNotBlank)
            ?: System.getProperty("user.home")
        return Path.of(base, "SKIPI", "servers.json")
    }

    fun loadDefault(): Result<DesktopServerLibrary> = load(defaultPath())

    fun load(path: Path): Result<DesktopServerLibrary> = runCatching {
        if (!Files.exists(path)) return@runCatching DesktopServerLibrary()
        val content = Files.readString(path, StandardCharsets.UTF_8)
        // A blank file is a save cut short, not an empty library: it fails to parse and a copy of it is kept.
        json.decodeFromString<DesktopServerLibrary>(content).normalized()
    }

    fun saveDefault(library: DesktopServerLibrary): Result<Unit> = save(defaultPath(), library)

    fun save(path: Path, library: DesktopServerLibrary): Result<Unit> = runCatching {
        val normalized = library.normalized()
        path.parent?.let(Files::createDirectories)
        writeTextAtomically(path, json.encodeToString(normalized))
    }

    fun add(
        library: DesktopServerLibrary,
        server: ProxyServer<*>,
        subscriptionId: Int? = null,
    ): DesktopServerLibrary {
        val nextId = library.effectiveNextServerId
        check(nextId < Int.MAX_VALUE && library.servers.none { it.id == nextId }) {
            "No desktop server IDs remain"
        }
        val servers = library.servers + DesktopStoredProxyServer(
            id = nextId,
            serverJson = server.encodePersistedProxyServer(),
            subscriptionId = subscriptionId,
        )
        return library.copy(
            selectedServerId = nextId,
            servers = servers,
            nextServerId = nextIdAfter(servers),
        )
    }

    /**
     * Replaces exactly one subscription group, leaving manual servers and the
     * rest of the subscription catalogue untouched. This mirrors Android's
     * subscription update semantics and prevents duplicate servers on refresh.
     */
    fun replaceSubscriptionServers(
        library: DesktopServerLibrary,
        subscriptionId: Int,
        servers: List<ProxyServer<*>>,
    ): DesktopServerLibrary {
        val nextServerId = library.effectiveNextServerId
        val existingRecords = library.servers.map { stored ->
            SubscriptionServerRecord(
                id = stored.id,
                subscriptionId = stored.subscriptionId,
                server = stored.decode().getOrNull(),
            )
        }
        val portable = replaceSubscriptionServerGroup(
            library = SubscriptionServerLibrary(
                selectedServerId = library.selectedServerId,
                servers = existingRecords,
            ),
            subscriptionId = subscriptionId,
            incoming = servers,
            firstNewServerId = nextServerId,
        )
        // A record the replacement passed through untouched (the same decoded object, same subscription) keeps its
        // stored text: only the refreshed subscription's servers are encoded again, not the whole library.
        val storedById = library.servers.associateBy(DesktopStoredProxyServer::id)
        val existingById = existingRecords.associateBy(SubscriptionServerRecord::id)
        val updatedServers = portable.servers.map { record ->
            val existing = existingById[record.id]
            if (existing != null && existing.server === record.server && existing.subscriptionId == record.subscriptionId) {
                return@map storedById.getValue(record.id)
            }
            val stored = record.server?.let { server ->
                DesktopStoredProxyServer(
                    id = record.id,
                    serverJson = server.encodePersistedProxyServer(),
                    subscriptionId = record.subscriptionId,
                )
            }
            stored ?: storedById.getValue(record.id)
        }
        return library.copy(
            selectedServerId = portable.selectedServerId,
            servers = updatedServers,
            nextServerId = maxOf(nextServerId, nextIdAfter(updatedServers)),
        ).normalized()
    }

    fun removeSubscriptionServers(library: DesktopServerLibrary, subscriptionId: Int): DesktopServerLibrary {
        val deletedIds = library.servers.asSequence()
            .filter { stored -> stored.subscriptionId == subscriptionId }
            .map(DesktopStoredProxyServer::id)
            .toSet()
        if (deletedIds.isEmpty()) return library

        val catalog = ProxyServerCatalog(
            servers = library.servers.mapNotNull { stored ->
                stored.decode().getOrNull()?.let { server ->
                    ProxyServerRecord(
                        id = stored.id,
                        server = server,
                        sourceSubscriptionId = stored.subscriptionId,
                    )
                }
            },
            nextServerId = library.effectiveNextServerId,
            selectedServerId = library.selectedServerId ?: 0,
        )
        val cleaned = deleteProxyServerRecords(catalog, deletedIds)
        val cleanedById = cleaned.servers.associateBy(ProxyServerRecord::id)
        val remaining = library.servers.asSequence()
            .filterNot { stored -> stored.id in deletedIds }
            .map { stored ->
                val before = stored.decode().getOrNull()
                val after = cleanedById[stored.id]
                if (before != null && after != null && before != after.server) {
                    stored.copy(
                        serverJson = after.server.encodePersistedProxyServer(),
                        subscriptionId = after.sourceSubscriptionId,
                    )
                } else {
                    stored
                }
            }
            .toList()
        val selectedWasRemoved = library.selectedServerId?.let { selectedId ->
            selectedId in deletedIds
        } == true
        return library.copy(
            selectedServerId = if (selectedWasRemoved) remaining.firstOrNull()?.id else library.selectedServerId,
            servers = remaining,
            nextServerId = maxOf(library.effectiveNextServerId, cleaned.nextServerId),
        ).normalized()
    }

    fun select(library: DesktopServerLibrary, serverId: Int): DesktopServerLibrary {
        require(library.servers.any { it.id == serverId }) { "Unknown desktop server ID: $serverId" }
        return library.copy(selectedServerId = serverId)
    }

    /** Updates an existing record in place instead of turning an edit into a duplicate server. */
    fun update(
        library: DesktopServerLibrary,
        serverId: Int,
        server: ProxyServer<*>,
    ): DesktopServerLibrary {
        val existing = library.servers.firstOrNull { stored -> stored.id == serverId }
            ?: error("Unknown desktop server ID: $serverId")
        return library.copy(
            servers = library.servers.map { stored ->
                if (stored.id == serverId) {
                    DesktopStoredProxyServer(
                        id = existing.id,
                        serverJson = server.encodePersistedProxyServer(),
                        subscriptionId = existing.subscriptionId,
                    )
                } else {
                    stored
                }
            },
        ).normalized()
    }

    fun remove(library: DesktopServerLibrary, serverId: Int): DesktopServerLibrary {
        val remaining = library.servers.filterNot { it.id == serverId }
        return library.copy(
            selectedServerId = if (library.selectedServerId == serverId) remaining.firstOrNull()?.id else library.selectedServerId,
            servers = remaining,
            nextServerId = library.effectiveNextServerId,
        ).normalized()
    }

    private fun DesktopServerLibrary.normalized(): DesktopServerLibrary {
        // Servers of a removed protocol are dropped here, so loading and saving both clear them;
        // their IDs stay below the high-water mark and are not reused.
        val distinctServers = servers.distinctBy(DesktopStoredProxyServer::id)
            .filterNot { stored -> stored.serverJson.isRemovedPersistedProxyServer() }
        val selected = selectedServerId?.takeIf { selectedId -> distinctServers.any { it.id == selectedId } }
        return copy(
            selectedServerId = selected,
            servers = distinctServers,
            nextServerId = maxOf(effectiveNextServerId, nextIdAfter(distinctServers)),
            pinnedServerIds = pinnedServerIds.intersect(distinctServers.mapTo(hashSetOf(), DesktopStoredProxyServer::id)),
        )
    }
}

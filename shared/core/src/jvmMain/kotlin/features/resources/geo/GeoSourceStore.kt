// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import features.resources.runtime.writeResourceFileAtomically
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The full geo files the app has downloaded or been given, one per source ([key]: a link, a picked file), shared by
 * every profile that reads it. A file is kept gzip-compressed (a quarter of its size) under a name of its own
 * content, so a reader never sees half of a new version; a manifest per source says which one is current and lists
 * its categories. Bundled files are not kept here: they are read from the app package.
 */
class GeoSourceStore(private val root: File) {
    @Serializable
    data class Entry(
        val key: String,
        /** Where it came from: a link, or a description of a picked file. */
        val origin: String,
        /** SHA-256 of the file itself (not of its compressed form): its version. */
        val version: String,
        val size: Long,
        /** When it was last fetched (or picked), whether it changed or not. */
        val savedAtMillis: Long,
        val etag: String? = null,
        val lastModified: String? = null,
        val codes: List<String> = emptyList(),
    )

    sealed interface PutResult {
        data class Saved(val entry: Entry) : PutResult
        data class Unchanged(val entry: Entry) : PutResult
        /** Not stored: not a geo file, or it lost categories still in use ([lostCodes]); the previous version stays. */
        data class Rejected(val reason: String, val lostCodes: Set<String> = emptySet(), val empty: Boolean = false) : PutResult
    }

    fun get(key: String): Entry? = synchronized(lock) {
        val manifest = manifestFile(key)
        if (!manifest.isFile) {
            cache.remove(key)
            return null
        }
        // Read from disk only when the manifest changed: rules ask for a source's categories once per rule.
        val stamp = manifest.lastModified() to manifest.length()
        val entry = cache[key]?.takeIf { it.first == stamp }?.second
            ?: runCatching { json.decodeFromString(Entry.serializer(), manifest.readText()) }.getOrNull()
                ?.also { cache[key] = stamp to it }
        entry?.takeIf { dataFile(it).isFile }
    }

    private val cache = HashMap<String, Pair<Pair<Long, Long>, Entry>>()

    fun keys(): Set<String> = root.listFiles { file -> file.name.endsWith(ManifestSuffix) }.orEmpty()
        .map { it.name.removeSuffix(ManifestSuffix) }
        .filterTo(LinkedHashSet()) { get(it) != null }

    /** The current version of [key], decompressed; null when there is none. */
    fun open(key: String): InputStream? = get(key)?.let { GZIPInputStream(dataFile(it).inputStream().buffered(), 64 * 1024) }

    /**
     * Stores [input] as the current version of [key]. Refused when it has no categories (an error page, a cut
     * download) or lacks one of [mustKeep] that the previous version had: the previous version then stays.
     */
    fun put(
        key: String,
        origin: String,
        input: InputStream,
        etag: String? = null,
        lastModified: String? = null,
        mustKeep: Set<String> = emptySet(),
    ): PutResult {
        require(key.isPlainKey()) { "Bad source key: $key" }
        root.mkdirs()
        val staged = File.createTempFile("geo-$key.", ".gz.tmp", root)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            input.use { source ->
                val counting = DigestInputStream(source, digest)
                GZIPOutputStream(staged.outputStream().buffered(64 * 1024), 64 * 1024).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = counting.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        size += read
                    }
                }
            }
            val version = digest.digest().joinToString("") { "%02x".format(it) }
            val codes = GZIPInputStream(staged.inputStream().buffered(), 64 * 1024).use(GeoDatFile::codes)
            if (codes.isEmpty()) return PutResult.Rejected("Not a geo file ($size bytes)", empty = size == 0L)
            synchronized(lock) {
                val previous = get(key)
                if (previous != null && previous.version == version) {
                    // Fetched again and found the same: it counts as fresh from now.
                    val refreshed = previous.copy(
                        etag = etag ?: previous.etag,
                        lastModified = lastModified ?: previous.lastModified,
                        savedAtMillis = System.currentTimeMillis(),
                    )
                    writeManifest(refreshed)
                    return PutResult.Unchanged(refreshed)
                }
                val lost = previous?.codes.orEmpty().toSet().intersect(mustKeep) - codes.toSet()
                if (lost.isNotEmpty()) return PutResult.Rejected("Lost categories in use: ${lost.joinToString()}", lost)
                val entry = Entry(key, origin, version, size, System.currentTimeMillis(), etag, lastModified, codes)
                val data = dataFile(entry)
                if (!data.isFile && !staged.renameTo(data)) {
                    staged.inputStream().use { input -> writeResourceFileAtomically(data) { input.copyTo(it) } }
                }
                writeManifest(entry)
                if (previous != null && previous.version != version) dataFile(previous).delete()
                return PutResult.Saved(entry)
            }
        } finally {
            staged.delete()
        }
    }

    /** The server said [key]'s version is current: it counts as fresh from now. Null when there is none. */
    fun touch(key: String): Entry? = synchronized(lock) {
        val entry = get(key) ?: return null
        entry.copy(savedAtMillis = System.currentTimeMillis()).also(::writeManifest)
    }

    /** Deletes what interrupted saves left behind, and data no manifest names. */
    fun deleteLeftovers() = synchronized(lock) {
        val current = keys().mapNotNull(::get).mapTo(HashSet()) { dataFile(it).name }
        root.listFiles().orEmpty().filter { file ->
            file.isFile && (file.name.endsWith(".tmp") || (file.name.endsWith(DataSuffix) && file.name !in current))
        }.forEach(File::delete)
    }

    fun remove(key: String) = synchronized(lock) {
        val entry = get(key)
        manifestFile(key).delete()
        cache.remove(key)
        entry?.let { dataFile(it).delete() }
        Unit
    }

    private fun writeManifest(entry: Entry) {
        val manifest = manifestFile(entry.key)
        writeResourceFileAtomically(manifest) { output ->
            output.write(json.encodeToString(Entry.serializer(), entry).encodeToByteArray())
        }
        cache[entry.key] = (manifest.lastModified() to manifest.length()) to entry
    }

    private fun manifestFile(key: String) = File(root, key + ManifestSuffix)

    private fun dataFile(entry: Entry) = File(root, "${entry.key}-${entry.version.take(16)}$DataSuffix")

    private fun String.isPlainKey() = isNotEmpty() && all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' } && !startsWith('.')

    private val lock = Any()

    companion object {
        private const val ManifestSuffix = ".json"
        private const val DataSuffix = ".dat.gz"
        private val json = Json { ignoreUnknownKeys = true }

        /** The key of a downloaded source: the link, with its scheme and host in lowercase, hashed. */
        fun keyOfUrl(url: String): String {
            val trimmed = url.trim()
            val schemeEnd = trimmed.indexOf("://")
            val normalized = if (schemeEnd <= 0) {
                trimmed
            } else {
                val hostEnd = trimmed.indexOf('/', schemeEnd + 3).let { if (it < 0) trimmed.length else it }
                trimmed.substring(0, hostEnd).lowercase() + trimmed.substring(hostEnd)
            }
            val digest = MessageDigest.getInstance("SHA-256").digest(normalized.encodeToByteArray())
            return "url-" + digest.take(10).joinToString("") { "%02x".format(it) }
        }
    }
}

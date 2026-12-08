// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import features.resources.runtime.writeResourceFileAtomically
import features.routing.usecase.GeoDatParser
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream

/** The full geo files a profile's files are cut from: bundled ones and those of a [GeoSourceStore]. */
interface GeoSources {
    /** The version [source] has now, or null when it is not available. */
    fun version(source: String): String?

    /** Every category of [source], lowercase; null when it is not available. */
    fun codes(source: String): List<String>?

    /** [source]'s full file, decompressed; null when it is not available. */
    fun open(source: String): InputStream?
}

/**
 * The geo files of one profile's folder, the folder the core reads. A file bound to a source ([bind]) holds only the
 * categories the profile's rules read, cut from the source when the core is about to start ([materialize]): a few
 * megabytes instead of the source's tens. Its full list of categories ([codes]) is the source's. A file that is not
 * bound (one of the old kind, a picked custom file) is read and kept as it is.
 */
class GeoProfileFiles(
    val dir: File,
    private val sources: GeoSources,
) {
    @Serializable
    private data class Binding(
        val source: String,
        /** The source version the file was cut from; null until it is. */
        val version: String? = null,
        /** The categories the file holds. */
        val built: List<String> = emptyList(),
    )

    data class Result(
        /** Files whose source is unavailable: they keep whatever they hold. */
        val unavailable: Set<String> = emptySet(),
        /** Categories the rules read that the source does not have, by file. */
        val missing: Map<String, Set<String>> = emptyMap(),
        /** Files cut again this time. */
        val rebuilt: Set<String> = emptySet(),
    )

    fun bind(fileName: String, source: String) = edit { bindings ->
        if (bindings[fileName]?.source != source) bindings[fileName] = Binding(source)
    }

    fun unbind(fileName: String) = edit { bindings -> bindings.remove(fileName) }

    /** The source [fileName] is cut from, or null when it is not bound. */
    fun source(fileName: String): String? = synchronized(lockOf(dir)) { readBindings()[fileName]?.source }

    /** The categories [fileName] was last cut to: the ones the profile's rules read. */
    fun builtCodes(fileName: String): Set<String> = synchronized(lockOf(dir)) { readBindings()[fileName]?.built.orEmpty().toSet() }

    /** The sources every file of the folder is cut from, by file. */
    fun sources(): Map<String, String> = synchronized(lockOf(dir)) { readBindings().mapValues { it.value.source } }

    /** Every category [fileName] can offer: its source's (lowercase), or the file's own as it spells them when it is not bound. */
    fun codes(fileName: String): List<String> {
        source(fileName)?.let { source -> sources.codes(source)?.let { return it } }
        val file = File(dir, fileName)
        if (!file.isFile || file.length() <= 0) return emptyList()
        // Cached by the file's size and time: rules ask once per rule.
        return GeoDatParser.parseTags(file)
    }

    /** Whether rules can read [fileName]: its source is available, or the file itself is there. */
    fun isAvailable(fileName: String): Boolean {
        source(fileName)?.let { source -> if (sources.version(source) != null) return true }
        val file = File(dir, fileName)
        return file.isFile && file.length() > 0
    }

    /**
     * Cuts every bound file of [required] (file -> categories the rules read) to exactly what it needs, unless it
     * already holds that from the source's current version. Unbound files are left as they are.
     */
    fun materialize(required: Map<String, Set<String>>): Result = synchronized(lockOf(dir)) {
        val bindings = readBindings().toMutableMap()
        val unavailable = LinkedHashSet<String>()
        val missing = LinkedHashMap<String, Set<String>>()
        val rebuilt = LinkedHashSet<String>()
        for ((fileName, codes) in required) {
            val binding = bindings[fileName] ?: continue
            val version = sources.version(binding.source)
            val sourceCodes = sources.codes(binding.source)?.toSet()
            if (version == null || sourceCodes == null) {
                unavailable += fileName
                continue
            }
            val wanted = codes.intersect(sourceCodes)
            (codes - sourceCodes).takeIf { it.isNotEmpty() }?.let { missing[fileName] = it }
            val target = File(dir, fileName)
            val current = binding.version == version && binding.built.containsAll(wanted) &&
                (wanted.isEmpty() || target.isFile)
            if (current) continue
            if (wanted.isEmpty()) {
                target.delete()
                bindings[fileName] = binding.copy(version = version, built = emptyList())
            } else {
                var found: Set<String> = emptySet()
                val input = sources.open(binding.source)
                if (input == null) {
                    unavailable += fileName
                    continue
                }
                input.use { source ->
                    writeResourceFileAtomically(target) { output -> found = GeoDatFile.trim(source, wanted, output) }
                }
                bindings[fileName] = binding.copy(version = version, built = found.toList())
            }
            rebuilt += fileName
        }
        writeBindings(bindings)
        Result(unavailable, missing, rebuilt)
    }

    private inline fun edit(change: (MutableMap<String, Binding>) -> Unit) = synchronized(lockOf(dir)) {
        val bindings = readBindings().toMutableMap()
        change(bindings)
        writeBindings(bindings)
    }

    // Rules ask for a file's categories once per rule: the bindings are read from disk only when they changed.
    private fun readBindings(): Map<String, Binding> {
        val file = File(dir, BindingsFileName)
        if (!file.isFile) return emptyMap()
        val stamp = file.lastModified() to file.length()
        cache[file.absolutePath]?.takeIf { it.first == stamp }?.let { return it.second }
        val bindings = runCatching { json.decodeFromString(bindingsSerializer, file.readText()) }.getOrDefault(emptyMap())
        cache[file.absolutePath] = stamp to bindings
        return bindings
    }

    private fun writeBindings(bindings: Map<String, Binding>) {
        val file = File(dir, BindingsFileName)
        if (bindings.isEmpty()) {
            file.delete()
            cache.remove(file.absolutePath)
            return
        }
        writeResourceFileAtomically(file) { output -> output.write(json.encodeToString(bindingsSerializer, bindings).encodeToByteArray()) }
        cache[file.absolutePath] = (file.lastModified() to file.length()) to bindings
    }

    companion object {
        /** Starts with a dot: the folder's file listing and the old migration skip it. */
        const val BindingsFileName = ".geo-sources.json"
        private val json = Json { ignoreUnknownKeys = true }
        private val bindingsSerializer = MapSerializer(String.serializer(), Binding.serializer())
        private val locks = HashMap<String, Any>()
        private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Pair<Long, Long>, Map<String, Binding>>>()
        private fun lockOf(dir: File): Any = synchronized(locks) { locks.getOrPut(dir.absolutePath) { Any() } }
    }
}

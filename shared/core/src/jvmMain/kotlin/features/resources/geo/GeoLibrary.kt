// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources.geo

import features.resources.ResourceFileGeoIpName
import features.resources.ResourceFileGeoIpOnlyCnPrivateName
import features.resources.ResourceFileGeoSiteName
import features.resources.ResourceFileSourceV2FlyGithub
import features.resources.ResourceFileUpdateSources
import features.resources.resourceFileSourceAssetDir
import features.resources.runtime.ResourceFileValidators
import features.resources.runtime.openDecompressedStream
import features.resources.runtime.writeResourceFileAtomically
import java.io.File
import java.io.InputStream
import java.io.FilterInputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Every full geo file the app can cut a profile's files from, by source:
 * - `url:<link>`: the version last downloaded from the link, or else the file bundled for that link, so a provider's
 *   config naming a bundled source works at once and a download only refreshes it;
 * - `store:<key>`: a file the user picked.
 *
 * Downloads live in a [GeoSourceStore] under `<xray>/geo/store`, one per link whichever profiles read it.
 * [bundleStamp] changes when the app's bundled files may have (the package's update time).
 */
class GeoLibrary(
    xrayRootDir: File,
    private val openAsset: (String) -> InputStream?,
    bundleStamp: () -> String = { "" },
) : GeoSources {
    private val bundleStamp by lazy(bundleStamp)

    val store = GeoSourceStore(File(xrayRootDir, "geo/store"))
    private val bundledDir = File(xrayRootDir, "geo/bundled")

    /** Where downloads are written until they are kept; whatever is left there is a piece of an interrupted one. */
    val downloadsDir = File(xrayRootDir, "geo/downloads")
    private val bundledInfo = ConcurrentHashMap<String, BundledInfo>()

    private data class BundledInfo(val version: String, val codes: List<String>)

    override fun version(source: String): String? = storeEntry(source)?.version ?: bundledInfo(source)?.version

    override fun codes(source: String): List<String>? = storeEntry(source)?.codes ?: bundledInfo(source)?.codes

    override fun open(source: String): InputStream? {
        storeKey(source)?.let { key -> store.open(key)?.let { return it } }
        val asset = urlOf(source)?.let(::bundledAssetOf) ?: return null
        return openBundled(asset)
    }

    /** The links the files of [profileDir] are bound to that are neither downloaded nor bundled: they must be installed. */
    fun missingUrls(profileDir: File): List<String> = profile(profileDir).sources().values
        .filter { it.startsWith(UrlPrefix) && version(it) == null }
        .map { it.removePrefix(UrlPrefix) }
        .distinct()

    /** The profile view of [dir], whose files are cut from this library. */
    fun profile(dir: File) = GeoProfileFiles(dir, this)

    /**
     * Keeps [input], just downloaded from [url], as that link's version. A file identical to the bundled one is not
     * kept: the bundled one serves it.
     */
    fun save(
        url: String,
        input: InputStream,
        etag: String? = null,
        lastModified: String? = null,
        mustKeep: Set<String> = emptySet(),
    ): GeoSourceStore.PutResult {
        val key = GeoSourceStore.keyOfUrl(url)
        val result = store.put(key, url.trim(), input, etag, lastModified, mustKeep)
        val entry = when (result) {
            is GeoSourceStore.PutResult.Saved -> result.entry
            is GeoSourceStore.PutResult.Unchanged -> result.entry
            is GeoSourceStore.PutResult.Rejected -> return result
        }
        if (entry.version == bundledInfo(urlSource(url))?.version) {
            store.remove(key)
            writeChecked(key, ResourceFileValidators(etag, lastModified))
        } else {
            checkedFile(key).delete()
        }
        return result
    }

    /**
     * When [source] was last fetched, whether it changed or not; null when it never was (a bundled file serves it).
     * The automatic update counts its interval from here.
     */
    fun fetchedAtMillis(source: String): Long? {
        storeEntry(source)?.let { return it.savedAtMillis }
        val key = urlOf(source)?.let(GeoSourceStore::keyOfUrl) ?: return null
        return readChecked(key)?.first
    }

    /**
     * What identifies the version [url] serves now as its server sent it, for a conditional fetch; null when there is
     * nothing to ask about (never fetched, or the server sent neither ETag nor Last-Modified).
     */
    fun validatorsOf(url: String): ResourceFileValidators? {
        val validators = storeEntry(urlSource(url))?.let { ResourceFileValidators(it.etag, it.lastModified) }
            ?: readChecked(GeoSourceStore.keyOfUrl(url))?.second
        return validators?.takeUnless(ResourceFileValidators::isEmpty)
    }

    /** The server said [url]'s version is current: it counts as fetched now. False when [url] was never fetched. */
    fun markNotModified(url: String): Boolean {
        val key = GeoSourceStore.keyOfUrl(url)
        if (store.touch(key) != null) return true
        val (_, validators) = readChecked(key) ?: return false
        writeChecked(key, validators)
        return true
    }

    // A download identical to the bundled file is not kept, only when it was checked and what identified it:
    // the time, then `etag <value>` and `modified <value>` lines.
    private fun checkedFile(key: String) = File(bundledDir, "$key.checked")

    private fun readChecked(key: String): Pair<Long, ResourceFileValidators>? {
        val lines = checkedFile(key).takeIf(File::isFile)?.let { runCatching { it.readLines() }.getOrNull() } ?: return null
        val time = lines.firstOrNull()?.trim()?.toLongOrNull() ?: return null
        fun value(prefix: String) = lines.drop(1).firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix)
        return time to ResourceFileValidators(etag = value("etag "), lastModified = value("modified "))
    }

    private fun writeChecked(key: String, validators: ResourceFileValidators) {
        val text = buildString {
            append(System.currentTimeMillis())
            validators.etag?.takeIf(String::isNotBlank)?.let { append("\netag ").append(it.replace('\n', ' ')) }
            validators.lastModified?.takeIf(String::isNotBlank)?.let { append("\nmodified ").append(it.replace('\n', ' ')) }
        }
        runCatching { writeResourceFileAtomically(checkedFile(key)) { it.write(text.encodeToByteArray()) } }
    }

    /** The store key [source] reads its downloaded or picked version under, whether there is one or not. */
    fun storeKeyOf(source: String): String? = storeKey(source)

    private fun storeKey(source: String): String? = when {
        source.startsWith(UrlPrefix) -> GeoSourceStore.keyOfUrl(source.removePrefix(UrlPrefix))
        source.startsWith(StorePrefix) -> source.removePrefix(StorePrefix)
        else -> null
    }

    /** The downloaded or picked version [source] reads now; null when it reads a bundled file, or nothing. */
    fun storeEntry(source: String): GeoSourceStore.Entry? = storeKey(source)?.let(store::get)

    private fun urlOf(source: String): String? = source.takeIf { it.startsWith(UrlPrefix) }?.removePrefix(UrlPrefix)

    private fun bundledInfo(source: String): BundledInfo? {
        val asset = urlOf(source)?.let(::bundledAssetOf) ?: return null
        bundledInfo[asset]?.let { return it }
        val info = readCodesAsset(asset) ?: readCodesCache(asset) ?: scanBundled(asset) ?: return null
        bundledInfo[asset] = info
        return info
    }

    /** The list the build put beside the bundled file: `sha256 <hex>`, then a code per line. */
    private fun readCodesAsset(asset: String): BundledInfo? =
        runCatching { openAsset("$asset$CodesSuffix") }.getOrNull()?.use { input -> parseCodes(input.readBytes().decodeToString()) }

    private fun readCodesCache(asset: String): BundledInfo? {
        val file = cacheFile(asset)
        if (!file.isFile) return null
        val lines = file.readLines()
        if (lines.firstOrNull() != "stamp $bundleStamp") return null
        return parseCodes(lines.drop(1).joinToString("\n"))
    }

    /** Reads the bundled file once for its version and categories, and remembers them until the app changes. */
    private fun scanBundled(asset: String): BundledInfo? {
        val input = openBundled(asset) ?: return null
        val digest = MessageDigest.getInstance("SHA-256")
        val codes = HashingInputStream(input, digest).use { stream ->
            GeoDatFile.codes(stream).also { stream.readBytes() }
        }
        if (codes.isEmpty()) return null
        val info = BundledInfo(digest.digest().toHex(), codes)
        runCatching {
            writeResourceFileAtomically(cacheFile(asset)) { output ->
                output.write(("stamp $bundleStamp\nsha256 ${info.version}\n" + codes.joinToString("\n")).encodeToByteArray())
            }
        }
        return info
    }

    private fun parseCodes(text: String): BundledInfo? {
        val lines = text.lines().map(String::trim).filter(String::isNotEmpty)
        val version = lines.firstOrNull()?.takeIf { it.startsWith("sha256 ") }?.removePrefix("sha256 ")?.trim() ?: return null
        return BundledInfo(version, lines.drop(1).map(String::lowercase))
    }

    private fun openBundled(asset: String): InputStream? {
        for (candidate in listOf("$asset.xz", asset)) {
            val raw = runCatching { openAsset(candidate) }.getOrNull() ?: continue
            return openDecompressedStream(raw, candidate)
        }
        return null
    }

    private fun cacheFile(asset: String) = File(bundledDir, asset.replace('/', '_') + CodesSuffix)

    companion object {
        private const val UrlPrefix = "url:"
        private const val StorePrefix = "store:"
        private const val CodesSuffix = ".codes"

        fun urlSource(url: String) = UrlPrefix + url.trim()

        fun storeSource(key: String) = StorePrefix + key

        /** The bundled file that stands for [url] until it is downloaded, or null when the app bundles none for it. */
        fun bundledAssetOf(url: String): String? = BundledAssets[url.trim()]

        private val BundledAssets: Map<String, String> = buildMap {
            for (source in ResourceFileUpdateSources) {
                val dir = resourceFileSourceAssetDir(source.id) ?: continue
                put(source.geoIpUrl, "$dir/$ResourceFileGeoIpName")
                put(source.geoSiteUrl, "$dir/$ResourceFileGeoSiteName")
            }
            resourceFileSourceAssetDir(ResourceFileSourceV2FlyGithub)?.let { dir ->
                ResourceFileUpdateSources.forEach { put(it.geoIpOnlyCnPrivateUrl, "$dir/$ResourceFileGeoIpOnlyCnPrivateName") }
            }
        }

        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    }
}

/** Hashes every byte that passes, skipped ones too (a DigestInputStream lets skipped bytes through unhashed). */
private class HashingInputStream(input: InputStream, private val digest: MessageDigest) : FilterInputStream(input) {
    override fun read(): Int = super.read().also { if (it >= 0) digest.update(it.toByte()) }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        super.read(buffer, offset, length).also { if (it > 0) digest.update(buffer, offset, it) }

    override fun skip(count: Long): Long {
        val buffer = ByteArray(minOf(count, 64L * 1024).toInt().coerceAtLeast(1))
        var skipped = 0L
        while (skipped < count) {
            val read = read(buffer, 0, minOf(buffer.size.toLong(), count - skipped).toInt())
            if (read < 0) break
            skipped += read
        }
        return skipped
    }
}

// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.zip.ZipInputStream

abstract class UpdateResourceFileAssetsTask : DefaultTask() {
    @get:Input
    abstract val xrayCoreVersion: Property<String>

    @get:Input
    @get:Optional
    abstract val forceUpdate: Property<Boolean>

    @get:OutputFile
    abstract val xrayCoreFile: RegularFileProperty

    @get:OutputDirectory
    abstract val resourceFileAssetsDir: DirectoryProperty

    init {
        group = "resources"
        description = "Download and update bundled resource and geo file assets."
    }

    @TaskAction
    fun updateAssets() {
        val force = forceUpdate.orNull == true
        downloadZipEntry(
            url = xrayCoreArchiveUrl(),
            entryName = "xray",
            target = xrayCoreFile.get().asFile,
            force = force,
        )

        val assetsBaseDir = resourceFileAssetsDir.get().asFile
        BundledGeoResourceAssets.forEach { asset ->
            val target = File(assetsBaseDir, asset.relativePath)
            downloadFile(
                url = asset.url,
                target = target,
                force = force,
            )
            if (target.name.endsWith(".dat.xz")) writeGeoCodes(target)
        }
    }

    /**
     * Writes `<file>.codes` beside a bundled geo file: `sha256 <hex>` of the file itself, then its categories, one
     * per line. The app reads them from there instead of unpacking tens of megabytes to learn them.
     */
    private fun writeGeoCodes(xzFile: File) {
        val codesFile = File(xzFile.parentFile, xzFile.name.removeSuffix(".xz") + ".codes")
        if (codesFile.isFile && codesFile.lastModified() >= xzFile.lastModified()) return
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        // Read, never skip: a DigestInputStream lets skipped bytes through unhashed.
        val codes = java.security.DigestInputStream(org.tukaani.xz.XZInputStream(xzFile.inputStream().buffered()), digest).use { input ->
            geoDatCodes(java.io.BufferedInputStream(input, 64 * 1024)).also { input.readBytes() }
        }
        if (codes.isEmpty()) throw GradleException("${xzFile.name} holds no geo categories")
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        codesFile.writeText((listOf("sha256 $hex") + codes).joinToString(separator = "\n", postfix = "\n"))
        logger.lifecycle("Listed ${codes.size} categories of ${xzFile.name}")
    }

    private fun xrayCoreArchiveUrl(): String {
        val version = xrayCoreVersion.get()
        return "https://github.com/XTLS/Xray-core/releases/download/$version/Xray-android-arm64-v8a.zip"
    }

    private fun useExistingFile(target: File, force: Boolean): Boolean {
        if (force) return false
        if (target.isFile && target.length() > 0) {
            logger.lifecycle("Using existing ${target.absolutePath} (${target.length()} bytes)")
            return true
        }
        if (target.name.endsWith(".xz")) {
            val uncompressed = File(target.parentFile, target.name.removeSuffix(".xz"))
            if (uncompressed.isFile && uncompressed.length() > 0) {
                logger.lifecycle("Compressing existing ${uncompressed.name} -> ${target.name}")
                compressToXz(uncompressed, target)
                return true
            }
        }
        return false
    }

    private fun compressToXz(source: File, target: File) {
        target.parentFile.mkdirs()
        source.inputStream().buffered().use { input ->
            target.outputStream().buffered().use { output ->
                val xzOut = org.tukaani.xz.XZOutputStream(output, org.tukaani.xz.LZMA2Options(6))
                input.copyTo(xzOut)
                xzOut.finish()
            }
        }
    }

    private fun openConnectionWithRedirects(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        var redirects = 0
        while (redirects < 10) {
            val connection = (URI.create(currentUrl).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 120_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android; Mobile; rv:120.0) Gecko/120.0 Firefox/120.0")
            }
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_MOVED_TEMP ||
                status == HttpURLConnection.HTTP_MOVED_PERM ||
                status == HttpURLConnection.HTTP_SEE_OTHER ||
                status == 307 ||
                status == 308
            ) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                if (!location.isNullOrBlank()) {
                    currentUrl = if (location.startsWith("http")) location else URI.create(currentUrl).resolve(location).toString()
                    redirects++
                    continue
                }
            }
            return connection
        }
        throw GradleException("Too many redirects for $initialUrl")
    }

    private fun downloadZipEntry(url: String, entryName: String, target: File, force: Boolean) {
        if (useExistingFile(target, force)) return
        target.parentFile.mkdirs()
        logger.lifecycle("Downloading $url")
        try {
            val connection = openConnectionWithRedirects(url)
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    if (target.isFile && target.length() > 0) {
                        logger.warn("HTTP $code downloading $url; using existing ${target.absolutePath}")
                        return
                    }
                    throw GradleException("Failed to download $url: HTTP $code")
                }
                ZipInputStream(connection.inputStream).use { zip ->
                    var found = false
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (!entry.isDirectory && entry.name.substringAfterLast('/') == entryName) {
                            target.outputStream().use { output ->
                                zip.copyTo(output)
                            }
                            found = true
                            break
                        }
                        zip.closeEntry()
                    }
                    if (!found) {
                        if (target.isFile && target.length() > 0) {
                            logger.warn("Archive does not contain $entryName: $url; using existing ${target.absolutePath}")
                            return
                        }
                        throw GradleException("Archive does not contain $entryName: $url")
                    }
                }
            } finally {
                connection.disconnect()
            }
            if (target.length() <= 0) {
                target.delete()
                throw GradleException("Downloaded file is empty: $url")
            }
            logger.lifecycle("Updated ${target.absolutePath} (${target.length()} bytes)")
        } catch (e: Exception) {
            if (target.isFile && target.length() > 0) {
                logger.warn("Error downloading $url (${e.message}); using existing ${target.absolutePath}")
            } else {
                target.delete()
                throw (e as? GradleException ?: GradleException("Failed to download $url", e))
            }
        }
    }

    private fun downloadFile(url: String, target: File, force: Boolean) {
        if (useExistingFile(target, force)) return
        target.parentFile.mkdirs()
        logger.lifecycle("Downloading $url")
        try {
            val connection = openConnectionWithRedirects(url)
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    if (target.isFile && target.length() > 0) {
                        logger.warn("HTTP $code downloading $url; using existing ${target.absolutePath}")
                        return
                    }
                    throw GradleException("Failed to download $url: HTTP $code")
                }
                connection.inputStream.use { input ->
                    if (target.name.endsWith(".xz")) {
                        target.outputStream().buffered().use { fileOut ->
                            val xzOut = org.tukaani.xz.XZOutputStream(fileOut, org.tukaani.xz.LZMA2Options(6))
                            input.copyTo(xzOut)
                            xzOut.finish()
                        }
                    } else {
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            } finally {
                connection.disconnect()
            }
            if (target.length() <= 0) {
                target.delete()
                throw GradleException("Downloaded file is empty: $url")
            }
            logger.lifecycle("Updated ${target.absolutePath} (${target.length()} bytes)")
        } catch (e: Exception) {
            if (target.isFile && target.length() > 0) {
                logger.warn("Error downloading $url (${e.message}); using existing ${target.absolutePath}")
            } else {
                target.delete()
                throw (e as? GradleException ?: GradleException("Failed to download $url", e))
            }
        }
    }
}

private data class GeoResourceFileAsset(
    val relativePath: String,
    val url: String,
)

private val BundledGeoResourceAssets = listOf(
    // Loyalsoldier (default)
    GeoResourceFileAsset("geo/loyalsoldier/geoip.dat.xz", "https://github.com/Loyalsoldier/v2ray-rules-dat/releases/latest/download/geoip.dat"),
    GeoResourceFileAsset("geo/loyalsoldier/geosite.dat.xz", "https://github.com/Loyalsoldier/v2ray-rules-dat/releases/latest/download/geosite.dat"),

    // V2Fly
    GeoResourceFileAsset("geo/v2fly/geoip.dat.xz", "https://github.com/v2fly/geoip/releases/latest/download/geoip.dat"),
    GeoResourceFileAsset("geo/v2fly/geosite.dat.xz", "https://github.com/v2fly/domain-list-community/releases/latest/download/dlc.dat"),
    GeoResourceFileAsset("geo/v2fly/geoip-only-cn-private.dat.xz", "https://github.com/v2fly/geoip/releases/latest/download/geoip-only-cn-private.dat"),

    // Chocolate4U (Iran)
    GeoResourceFileAsset("geo/chocolate4u/geoip.dat.xz", "https://github.com/Chocolate4U/Iran-v2ray-rules/releases/latest/download/geoip.dat"),
    GeoResourceFileAsset("geo/chocolate4u/geosite.dat.xz", "https://github.com/Chocolate4U/Iran-v2ray-rules/releases/latest/download/geosite.dat"),

    // RunetFreedom (Russia)
    GeoResourceFileAsset("geo/runetfreedom/geoip.dat.xz", "https://github.com/runetfreedom/russia-v2ray-rules-dat/releases/latest/download/geoip.dat"),
    GeoResourceFileAsset("geo/runetfreedom/geosite.dat.xz", "https://github.com/runetfreedom/russia-v2ray-rules-dat/releases/latest/download/geosite.dat"),

    // Roscomvpn (Russia)
    GeoResourceFileAsset("geo/roscomvpn/geoip.dat.xz", "https://cdn.jsdelivr.net/gh/hydraponique/roscomvpn-geoip/release/geoip.dat"),
    GeoResourceFileAsset("geo/roscomvpn/geosite.dat.xz", "https://cdn.jsdelivr.net/gh/hydraponique/roscomvpn-geosite/release/geosite.dat"),

    // Direct CIDR lists
    GeoResourceFileAsset("xray/direct-cidr-v4.txt.xz", "https://raw.githubusercontent.com/mayaxcn/china-ip-list/master/chnroute.txt"),
    GeoResourceFileAsset("xray/direct-cidr-v6.txt.xz", "https://raw.githubusercontent.com/mayaxcn/china-ip-list/master/chnroute_v6.txt"),
)

/** The codes of a GeoSite/GeoIP list (entries in field 1, each with its country_code in field 1), lowercase. */
private fun geoDatCodes(input: java.io.InputStream): List<String> {
    fun varint(): Long? {
        var value = 0L
        var shift = 0
        while (true) {
            val byte = input.read()
            if (byte < 0) return if (shift == 0) null else throw GradleException("Truncated geo file")
            value = value or ((byte and 0x7F).toLong() shl shift)
            if (byte and 0x80 == 0) return value
            shift += 7
        }
    }
    val buffer = ByteArray(64 * 1024)
    fun skip(count: Long) {
        var rest = count
        while (rest > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), rest).toInt())
            if (read < 0) throw GradleException("Truncated geo file")
            rest -= read
        }
    }
    val codes = LinkedHashSet<String>()
    while (true) {
        val key = varint() ?: break
        if (key != 0x0AL) throw GradleException("Not a geo file")
        val length = varint() ?: throw GradleException("Truncated geo file")
        if (varint() != 0x0AL) throw GradleException("Entry without a code")
        val codeLength = varint() ?: throw GradleException("Truncated geo file")
        val code = ByteArray(codeLength.toInt()).also { bytes ->
            var offset = 0
            while (offset < bytes.size) {
                val read = input.read(bytes, offset, bytes.size - offset)
                if (read < 0) throw GradleException("Truncated geo file")
                offset += read
            }
        }
        codes += code.decodeToString().trim().lowercase()
        val headBytes = 1 + varintSize(codeLength) + codeLength
        skip(length - headBytes)
    }
    return codes.toList()
}

private fun varintSize(value: Long): Int {
    var size = 1
    var rest = value ushr 7
    while (rest != 0L) {
        size++
        rest = rest ushr 7
    }
    return size
}

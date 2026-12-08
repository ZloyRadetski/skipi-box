// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package features.resources

import features.config.TrafficConfigCustomResourceFile
import features.resources.geo.GeoLibrary
import features.resources.geo.GeoSourceStore
import features.resources.runtime.openDecompressedStream
import features.resources.runtime.ResourceFileValidators
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream

/**
 * File operations bound to one captured profile scope.
 * Platform adapters supply [atomicWrite], which must atomically publish nonempty content and leave the previous target intact
 * on failure.
 *
 * With a [geoLibrary] the geo files (geoip, geosite, the CN/private list) are not copied into the profile: they are
 * bound to their source (a preset's link, a picked file) in the library, and cut to what the rules read just before
 * the core starts. Without one, each profile holds full copies, as before.
 */
class ResourceSnapshotFiles(
    private val xrayRootDir: File,
    private val scope: ResourceFileScope?,
    private val atomicWrite: (File, (OutputStream) -> Unit) -> Unit,
    private val geoLibrary: GeoLibrary? = null,
) {
    val dataDir: File = scope?.let { resourceScope ->
        File(File(xrayRootDir, ProfilesDirectoryName), resourceScope.trafficConfigId.toString())
    } ?: xrayRootDir

    fun file(kind: ResourceFileKind): File {
        val parent = if (kind == ResourceFileKind.XrayCore) xrayRootDir else dataDir
        return File(parent, kind.fileName)
    }

    fun file(customFile: TrafficConfigCustomResourceFile): File {
        // The shared sanitizer keeps ':' for Android parity; on disk it would
        // address an NTFS alternate data stream on Windows.
        return File(dataDir, resourceFileName(customFile).replace(':', '_'))
    }

    fun currentStatus(
        customResourceFiles: List<TrafficConfigCustomResourceFile> = emptyList(),
    ): ResourceFilesStatus {
        return ResourceFilesStatus(
            geoIp = geoStatus(ResourceFileKind.GeoIp),
            geoSite = geoStatus(ResourceFileKind.GeoSite),
            geoIpOnlyCnPrivate = geoStatus(ResourceFileKind.GeoIpOnlyCnPrivate),
            directCidrIpv4 = file(ResourceFileKind.DirectCidrIpv4).toStatus(),
            directCidrIpv6 = file(ResourceFileKind.DirectCidrIpv6).toStatus(),
            xrayCore = file(ResourceFileKind.XrayCore).toStatus(),
            customResourceFiles = customResourceFiles.map { customFile ->
                CustomResourceFileStatus(
                    file = customFile,
                    status = geoStatus(file(customFile)),
                )
            },
        )
    }

    fun ensureBundledFiles(
        resourceFileSource: Int,
        bundledUpdatedAtMillis: Long,
        restoreAfterPackageUpdate: Boolean,
        openAsset: (String) -> InputStream?,
        onRestoreFailure: (ResourceFileKind, Throwable) -> Unit,
    ) {
        val sourceChanged = requiresBundledResourceSourceActivation(
            isProfileScoped = scope != null,
            storedSource = storedResourceFileSource(),
            requestedSource = resourceFileSource,
        )
        var allOk = true
        ResourceFileKind.entries.forEach { kind ->
            if (kind == ResourceFileKind.XrayCore) return@forEach
            val geoUrl = geoUrlOf(kind, resourceFileSource)
            if (geoLibrary != null && geoUrl != null) {
                try {
                    bindGeoFile(kind, geoUrl, sourceChanged, bundledUpdatedAtMillis)
                } catch (error: Throwable) {
                    allOk = false
                    onRestoreFailure(kind, error)
                }
                return@forEach
            }
            // Bound elsewhere (by a scope that carried its links): never copied in whole again.
            if (geoLibrary != null && kind.isGeo() && geoLibrary.profile(dataDir).source(kind.fileName) != null) return@forEach
            val target = file(kind)
            if (
                !sourceChanged && !target.shouldRestoreBundled(
                    kind = kind,
                    resourceFileSource = resourceFileSource,
                    bundledUpdatedAtMillis = bundledUpdatedAtMillis,
                    restoreAfterPackageUpdate = restoreAfterPackageUpdate,
                )
            ) {
                return@forEach
            }
            // A kind the provider never ships has nothing to restore; failing here would keep the source
            // uncommitted forever and re-restore (and overwrite) every file on each preparation.
            if (!kind.hasBundledAsset(resourceFileSource)) return@forEach
            try {
                restoreBundled(kind, resourceFileSource, openAsset)
            } catch (error: Throwable) {
                allOk = false
                onRestoreFailure(kind, error)
            }
        }
        if (allOk) {
            markResourceFileSource(resourceFileSource)
        }
    }

    fun restoreBundled(
        kind: ResourceFileKind,
        resourceFileSource: Int,
        openAsset: (String) -> InputStream?,
    ) {
        require(kind != ResourceFileKind.XrayCore) { "Xray core must be restored through the locked publisher" }
        val geoUrl = geoUrlOf(kind, resourceFileSource)
        if (geoLibrary != null && geoUrl != null && GeoLibrary.bundledAssetOf(geoUrl) != null) {
            // The link serves its bundled file again once its download is forgotten.
            geoLibrary.store.remove(GeoSourceStore.keyOfUrl(geoUrl))
            geoLibrary.profile(dataDir).bind(kind.fileName, GeoLibrary.urlSource(geoUrl))
            file(kind).delete()
            return
        }
        val assetPath = kind.bundledAssetPathOrNull(resourceFileSource)
            ?: kind.bundledAssetPathOrNull(ResourceFileSourceLoyalsoldierGithub)
            ?: error("Bundled ${kind.fileName} is unavailable")
        val (rawStream, resolvedPath) = openBundledAssetStream(assetPath, kind.fileName, openAsset)
        rawStream.use { rawInput ->
            openDecompressedStream(rawInput, resolvedPath).use { decompressedInput ->
                dataDir.mkdirs()
                atomicWrite(file(kind)) { output -> decompressedInput.copyTo(output) }
            }
        }
    }

    /**
     * Migrates the pre-profile shared directory into the first opened profile once.
     * The profile source marker is written before the global migration marker to preserve
     * the existing retry behavior if publishing the global marker fails.
     */
    fun migrateLegacyFilesIfNeeded(resourceFileSource: Int) {
        if (scope == null || sourceMarkerFile().isFile || legacyMigrationMarkerFile().isFile) return
        val migrationMarker = legacyMigrationMarkerFile()
        synchronized(migrationLockFor(migrationMarker)) {
            if (sourceMarkerFile().isFile || migrationMarker.isFile) return
            dataDir.mkdirs()
            xrayRootDir.listFiles()
                .orEmpty()
                .asSequence()
                .filter { legacyFile ->
                    legacyFile.isFile &&
                        legacyFile.name != ResourceFileKind.XrayCore.fileName &&
                        !legacyFile.name.startsWith('.')
                }
                .forEach { legacyFile ->
                    val target = File(dataDir, legacyFile.name)
                    if (!target.isFile || target.length() <= 0) {
                        legacyFile.inputStream().use { input ->
                            atomicWrite(target) { output -> input.copyTo(output) }
                        }
                    }
                }
            markResourceFileSource(resourceFileSource)
            atomicWrite(migrationMarker) { output ->
                output.write(LegacyMigrationMarkerValue.toByteArray(Charsets.UTF_8))
            }
        }
    }

    fun markResourceFileSource(resourceFileSource: Int) {
        if (scope == null) return
        atomicWrite(sourceMarkerFile()) { output ->
            output.write(resourceFileSource.toString().toByteArray(Charsets.UTF_8))
        }
    }

    fun replace(kind: ResourceFileKind, openInput: () -> InputStream) {
        require(kind != ResourceFileKind.XrayCore) { "Xray core must be replaced through the locked publisher" }
        if (geoLibrary != null && kind.isGeo()) {
            // A picked geo file is a source of its own: this profile reads it until its source changes.
            val key = "pick-${scope?.trafficConfigId ?: 0}-${kind.fileName.substringBefore('.')}"
            val result = openInput().use { input -> geoLibrary.store.put(key, "picked ${kind.fileName}", input) }
            if (result is GeoSourceStore.PutResult.Rejected) {
                error(if (result.empty) "${kind.fileName} is empty" else "${kind.fileName} is not a geo file")
            }
            geoLibrary.profile(dataDir).bind(kind.fileName, GeoLibrary.storeSource(key))
            file(kind).delete()
            return
        }
        replace(file(kind), openInput)
    }

    /**
     * Moves a built-in geo file just downloaded into this profile's folder into the shared library, under its link,
     * and binds the profile to it. False, and the file left as it is, when there is no library or it is not a geo file.
     */
    fun adoptDownloaded(download: ResourceFileUpdateDownload, validators: ResourceFileValidators? = null): Boolean {
        val library = geoLibrary ?: return false
        val builtIn = download.sharedGeo() ?: return false
        val target = file(builtIn.kind)
        val url = builtIn.url
        if (!target.isFile || target.length() <= 0) return false
        val profile = library.profile(dataDir)
        val result = target.inputStream().use { input ->
            library.save(url, input, validators?.etag, validators?.lastModified, mustKeep = profile.builtCodes(target.name))
        }
        if (result is GeoSourceStore.PutResult.Rejected) return false
        profile.bind(target.name, GeoLibrary.urlSource(url))
        target.delete()
        return true
    }

    /**
     * What identifies the version [download]'s link serves now, so the update asks the server whether it changed;
     * null for files fetched whole every time (text lists, custom files) and links never fetched.
     */
    fun geoValidators(download: ResourceFileUpdateDownload): ResourceFileValidators? {
        val library = geoLibrary ?: return null
        val builtIn = download.sharedGeo() ?: return null
        return library.validatorsOf(builtIn.url)
    }

    /**
     * The server said [download]'s file did not change: the version the library has counts as fetched now, and the
     * profile reads it. False when there is nothing to keep (the update then fetches the file whole).
     */
    fun keepNotModified(download: ResourceFileUpdateDownload): Boolean {
        val library = geoLibrary ?: return false
        val builtIn = download.sharedGeo() ?: return false
        if (!library.markNotModified(builtIn.url)) return false
        library.profile(dataDir).bind(builtIn.kind.fileName, GeoLibrary.urlSource(builtIn.url))
        return true
    }

    // Custom files stay whole in the profile: several may share a name and download side by side.
    private fun ResourceFileUpdateDownload.sharedGeo(): ResourceFileUpdateDownload.BuiltIn? =
        (this as? ResourceFileUpdateDownload.BuiltIn)?.takeIf { it.kind.isGeo() }

    fun replaceCustom(customFile: TrafficConfigCustomResourceFile, openInput: () -> InputStream) {
        val target = file(customFile)
        if (isReservedName(target)) return
        replace(target, openInput)
    }

    fun deleteCustom(customFile: TrafficConfigCustomResourceFile) {
        val target = file(customFile)
        if (isReservedName(target)) return
        target.delete()
    }

    fun renameCustom(
        previousFile: TrafficConfigCustomResourceFile,
        customFile: TrafficConfigCustomResourceFile,
    ) {
        val source = file(previousFile)
        val target = file(customFile)
        if (isReservedName(source) || isReservedName(target)) return
        if (source.absolutePath == target.absolutePath) return
        if (!source.isFile) return

        dataDir.mkdirs()
        // Replace in one atomic step: deleting the target first loses it when the move and the copy below both
        // fail (and Files.move with REPLACE_EXISTING alone deletes the target before it moves on some systems).
        val moved = try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            true
        } catch (_: IOException) {
            false
        }
        if (!moved) {
            source.inputStream().use { input ->
                atomicWrite(target) { output -> input.copyTo(output) }
            }
            source.delete()
        }
    }

    private fun replace(target: File, openInput: () -> InputStream) {
        dataDir.mkdirs()
        // One streamed pass through the adapter's atomic, locked write: no fixed temp sibling to leak or
        // race on, and an empty body aborts before the previous file is touched.
        openInput().use { input ->
            atomicWrite(target) { output ->
                if (input.copyTo(output) <= 0L) error("${target.name} is empty")
            }
        }
    }

    private fun isReservedName(file: File): Boolean = isReservedResourceFileName(file.name)

    private fun ResourceFileKind.isGeo() =
        this == ResourceFileKind.GeoIp || this == ResourceFileKind.GeoSite || this == ResourceFileKind.GeoIpOnlyCnPrivate

    /**
     * The link [kind] is read from: the preset's, or the custom source's own; null for files that are not geo files,
     * and for a custom source whose links this scope does not carry.
     */
    private fun geoUrlOf(kind: ResourceFileKind, resourceFileSource: Int): String? {
        if (!kind.isGeo()) return null
        if (resourceFileSource == ResourceFileSourceCustom) return scope?.geoUrls?.get(kind.fileName)?.trim()?.takeIf(String::isNotEmpty)
        val source = resourceFileUpdateSourceAt(resourceFileSource)
        return when (kind) {
            ResourceFileKind.GeoIp -> source.geoIpUrl
            ResourceFileKind.GeoSite -> source.geoSiteUrl
            else -> source.geoIpOnlyCnPrivateUrl
        }
    }

    /**
     * Binds [kind] to [url]. A full file of the old kind goes: one this very source downloaded after the app was
     * installed ([bundledUpdatedAtMillis]) moves into the library first, a bundled copy is simply dropped. A file
     * bound elsewhere (a picked one, another link) stays bound until the profile's source changes.
     */
    private fun bindGeoFile(kind: ResourceFileKind, url: String, sourceChanged: Boolean, bundledUpdatedAtMillis: Long) {
        val library = geoLibrary ?: return
        val profile = library.profile(dataDir)
        val wanted = GeoLibrary.urlSource(url)
        val bound = profile.source(kind.fileName)
        if (bound == wanted) return
        // A picked file stays until the source changes; another link (an edited custom one) gives way at once.
        if (bound != null && !sourceChanged && !bound.startsWith(GeoLibrary.urlSource(""))) return
        val legacy = file(kind)
        if (bound == null && !sourceChanged && legacy.isFile && legacy.length() > 0 && legacy.lastModified() > bundledUpdatedAtMillis) {
            legacy.inputStream().use { input -> library.save(url, input) }
        }
        profile.bind(kind.fileName, wanted)
        legacy.delete()
    }

    private fun geoStatus(kind: ResourceFileKind): ResourceFileStatus = geoStatus(file(kind))

    /** A bound file's status is its source's: whether it is available, its full size and when it was downloaded. */
    private fun geoStatus(target: File): ResourceFileStatus {
        val library = geoLibrary ?: return target.toStatus()
        val profile = library.profile(dataDir)
        val source = profile.source(target.name) ?: return target.toStatus()
        val entry = library.storeEntry(source)
        return ResourceFileStatus(
            exists = profile.isAvailable(target.name),
            sizeBytes = entry?.size ?: target.takeIf { it.isFile }?.length() ?: 0L,
            updatedAtMillis = library.fetchedAtMillis(source) ?: 0L,
        )
    }

    private fun storedResourceFileSource(): Int? {
        return sourceMarkerFile()
            .takeIf(File::isFile)
            ?.readText()
            ?.trim()
            ?.toIntOrNull()
    }

    private fun sourceMarkerFile(): File = File(dataDir, ResourceSourceMarkerFileName)

    private fun legacyMigrationMarkerFile(): File = File(xrayRootDir, LegacyMigrationMarkerFileName)

    private fun openBundledAssetStream(
        assetPath: String,
        fallbackFileName: String,
        openAsset: (String) -> InputStream?,
    ): Pair<InputStream, String> {
        val candidates = listOf(
            "$assetPath.xz",
            assetPath,
            "$fallbackFileName.xz",
            fallbackFileName,
        )
        for (candidate in candidates) {
            val stream = runCatching { openAsset(candidate) }.getOrNull()
            if (stream != null) {
                return stream to candidate
            }
        }
        throw FileNotFoundException("Bundled asset unavailable: $assetPath (fallback: $fallbackFileName)")
    }

    private fun ResourceFileKind.hasBundledAsset(resourceFileSource: Int): Boolean {
        return bundledAssetPathOrNull(resourceFileSource) != null
    }

    private fun ResourceFileKind.bundledAssetPathOrNull(resourceFileSource: Int): String? {
        val providerDir = resourceFileSourceAssetDir(resourceFileSource)
        return when (this) {
            ResourceFileKind.GeoIp,
            ResourceFileKind.GeoSite ->
                if (providerDir != null) "$providerDir/$fileName" else fileName
            // Only the v2fly bundle ships the CN/private list.
            ResourceFileKind.GeoIpOnlyCnPrivate -> when {
                providerDir == null -> fileName
                resourceFileSource == ResourceFileSourceV2FlyGithub -> "$providerDir/$fileName"
                else -> null
            }
            ResourceFileKind.DirectCidrIpv4,
            ResourceFileKind.DirectCidrIpv6 ->
                "$XrayBundledResourceFilesDir/$fileName"
            ResourceFileKind.XrayCore -> error("Xray core is restored from native libraries")
        }
    }

    private fun File.shouldRestoreBundled(
        kind: ResourceFileKind,
        resourceFileSource: Int,
        bundledUpdatedAtMillis: Long,
        restoreAfterPackageUpdate: Boolean,
    ): Boolean {
        return shouldRestoreBundledResourceFile(
            kind = kind,
            resourceFileSource = resourceFileSource,
            targetExists = exists(),
            targetLength = takeIf { exists() }?.length() ?: 0L,
            targetLastModifiedMillis = takeIf { exists() }?.lastModified() ?: 0L,
            bundledUpdatedAtMillis = bundledUpdatedAtMillis,
            restoreAfterPackageUpdate = restoreAfterPackageUpdate,
        )
    }

    private fun migrationLockFor(marker: File): Any {
        return synchronized(MigrationLocks) {
            MigrationLocks.getOrPut(marker.absolutePath) { Any() }
        }
    }

    private fun File.toStatus(): ResourceFileStatus {
        return ResourceFileStatus(
            exists = exists() && length() > 0,
            sizeBytes = takeIf { exists() }?.length() ?: 0,
            updatedAtMillis = takeIf { exists() }?.lastModified() ?: 0,
        )
    }

    private companion object {
        const val ProfilesDirectoryName = "profiles"
        const val XrayBundledResourceFilesDir = "xray"
        const val ResourceSourceMarkerFileName = ".resource-source"
        const val LegacyMigrationMarkerFileName = ".profile-resources-migrated-v1"
        const val LegacyMigrationMarkerValue = "done"
        val MigrationLocks = mutableMapOf<String, Any>()
    }
}

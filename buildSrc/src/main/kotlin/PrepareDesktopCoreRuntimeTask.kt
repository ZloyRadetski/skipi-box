import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * Stages an in-process SKIPI Core library and the Xray geo data it consumes.
 *
 * The native library is deliberately supplied by the sibling `skipi-core`
 * checkout (or an explicit Gradle property). It is never substituted with an
 * `xray.exe` executable.
 */
abstract class PrepareDesktopCoreRuntimeTask : DefaultTask() {
    @get:Input
    abstract val coreVersion: Property<String>

    @get:Input
    abstract val coreLibraryPath: Property<String>

    /**
     * The library itself, so that a rebuilt Core is staged again. Tracking only [coreLibraryPath]
     * left this task up to date after the Go sources changed and shipped a stale library.
     */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val coreLibraryFile: RegularFileProperty

    /**
     * libcronet (libcronet.dll, .so or .dylib), the NaiveProxy network stack. The Core loads it from its own
     * folder, so it is taken from beside the source library and staged beside the staged one.
     */
    @get:Input
    abstract val cronetLibraryName: Property<String>

    /** The libcronet beside the source library, tracked like [coreLibraryFile]; may be missing until checked. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val cronetLibraryFile: ConfigurableFileCollection

    @get:Input
    abstract val coreLicensePath: Property<String>

    @get:Input
    abstract val outputLibraryName: Property<String>

    @get:Input
    abstract val xrayVersion: Property<String>

    @get:Input
    abstract val expectedGeoArchiveSha256: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    init {
        group = "distribution"
        description = "Stages the in-process SKIPI Core desktop library and verified geo assets."
    }

    @TaskAction
    fun prepare() {
        val expectedChecksum = expectedGeoArchiveSha256.get().lowercase()
        require(expectedChecksum.matches(Regex("[0-9a-f]{64}"))) {
            "The configured Xray geo archive checksum must be a SHA-256 hex digest."
        }

        val sourceLibrary = File(coreLibraryPath.get()).absoluteFile
        require(sourceLibrary.isFile && sourceLibrary.length() > 0) {
            "SKIPI Core desktop library was not found at ${sourceLibrary.path}. " +
                "Build ../skipi-core with the Desktop shared-library command, or pass " +
                "-PskipiCoreDesktopLibrary=<path-to-${outputLibraryName.get()}>."
        }

        val destination = outputDirectory.get().asFile
        destination.mkdirs()
        // The folder outlives builds for other systems (a Linux build in the same checkout left libskipicore.so and
        // libcronet.so here, and every later Windows package carried 55 MB of them): only this system's go along.
        val ownLibraries = setOf(outputLibraryName.get(), cronetLibraryName.get())
        destination.listFiles().orEmpty()
            .filter { it.isFile && it.name in desktopNativeLibraryNames && it.name !in ownLibraries }
            .forEach { stale -> check(stale.delete()) { "Cannot remove ${stale.path} of another system" } }
        val destinationLibrary = File(destination, outputLibraryName.get())
        copyIfChanged(sourceLibrary, destinationLibrary)
        val sourceCronet = File(sourceLibrary.parentFile, cronetLibraryName.get())
        require(sourceCronet.isFile && sourceCronet.length() > 0) {
            "${cronetLibraryName.get()} (NaiveProxy) was not found beside the SKIPI Core library at ${sourceCronet.path}. " +
                "The Core build puts it there; for a released library take it from the same release " +
                "(or run scripts/fetch-cronet.sh of the Core into that folder)."
        }
        copyIfChanged(sourceCronet, File(destination, cronetLibraryName.get()))
        val sourceLicense = File(coreLicensePath.get()).absoluteFile
        require(sourceLicense.isFile && sourceLicense.length() > 0) {
            "SKIPI Core GPL license was not found at ${sourceLicense.path}."
        }
        copyIfChanged(sourceLicense, File(destination, "SKIPI_CORE_LICENSE.txt"))
        stageCoreAttribution(destination)

        val marker = File(destination, ".xray-geo-archive-sha256")
        if (!areGeoAssetsCurrent(destination, marker, expectedChecksum)) {
            downloadAndExtractGeoAssets(destination, marker, expectedChecksum)
        }
    }

    private fun stageCoreAttribution(destination: File) {
        File(destination, "SKIPI_CORE_SOURCE.txt").writeText(
            """
            SKIPI Core ${coreVersion.get()}
            Source code: https://github.com/ZloyRadetski/skipi-core
            License: GPL-3.0
            """.trimIndent() + System.lineSeparator(),
        )
    }

    private fun areGeoAssetsCurrent(destination: File, marker: File, expectedChecksum: String): Boolean =
        marker.isFile &&
            marker.readText().trim().equals(expectedChecksum, ignoreCase = true) &&
            geoRuntimeFiles.all { File(destination, it).isFile && File(destination, it).length() > 0 }

    private fun downloadAndExtractGeoAssets(destination: File, marker: File, expectedChecksum: String) {
        val archive = Files.createTempFile("skipi-xray-geo-", ".zip").toFile()
        try {
            val releaseUrl = "https://github.com/XTLS/Xray-core/releases/download/${xrayVersion.get()}/Xray-windows-64.zip"
            val actualChecksum = downloadArchive(releaseUrl, archive)
            if (!actualChecksum.equals(expectedChecksum, ignoreCase = true)) {
                throw GradleException(
                    "Xray geo archive checksum mismatch. Expected $expectedChecksum, got $actualChecksum.",
                )
            }
            extractGeoAssets(archive, destination)
            marker.writeText(expectedChecksum + System.lineSeparator())
        } finally {
            archive.delete()
        }
    }

    private fun downloadArchive(url: String, archive: File): String {
        val connection = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 300_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "SKIPI desktop distribution builder")
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw GradleException("Could not download Xray geo assets: HTTP ${connection.responseCode}.")
            }

            val digest = MessageDigest.getInstance("SHA-256")
            connection.inputStream.use { input ->
                archive.outputStream().buffered().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                    }
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        } finally {
            connection.disconnect()
        }
    }

    private fun extractGeoAssets(archive: File, destination: File) {
        ZipFile(archive).use { zip ->
            geoRuntimeFiles.forEach { fileName ->
                val entry = zip.entries().asSequence().firstOrNull {
                    !it.isDirectory && it.name.substringAfterLast('/') == fileName
                } ?: throw GradleException("The official Xray archive does not contain $fileName.")
                val target = File(destination, fileName)
                val temporary = File(destination, ".$fileName.download")
                zip.getInputStream(entry).use { input ->
                    temporary.outputStream().buffered().use { output -> input.copyTo(output) }
                }
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    private fun copyIfChanged(source: File, target: File) {
        if (target.isFile && target.length() == source.length() && sha256(target) == sha256(source)) return
        val temporary = File(target.parentFile, ".${target.name}.copy")
        Files.copy(source.toPath(), temporary.toPath(), StandardCopyOption.REPLACE_EXISTING)
        Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun sha256(file: File): String = file.inputStream().use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private companion object {
        val geoRuntimeFiles = listOf("geoip.dat", "geosite.dat", "LICENSE")

        /** The Core and libcronet of every desktop system. */
        val desktopNativeLibraryNames = setOf(
            "skipicore.dll", "libskipicore.so", "libskipicore.dylib",
            "libcronet.dll", "libcronet.so", "libcronet.dylib",
        )
    }
}

import java.io.File
import java.net.URI
import java.util.jar.Attributes
import java.util.jar.JarOutputStream
import java.util.jar.Manifest

/** The one jar on the launcher's class path; its manifest names the others. */
const val CLASS_PATH_JAR = "skipi-classpath.jar"

private const val CLASS_PATH_LINE = "app.classpath=\$APPDIR/"

/**
 * Replaces the jars listed in a jpackage launcher's [config] with one jar that names them in its manifest.
 *
 * On Linux the launcher prepares its start data in a child process and takes it back through a pipe with a single
 * read(), never checking that all of it came. With ~85 jar paths that is 13 KB, several pipe pages: on a busy system
 * the read sometimes returned the first part only, and the launcher died in setenv() before Java started: SKIPI just did
 * not open. Within one page (4096 bytes) the data comes whole.
 */
fun useClassPathJar(config: File) {
    val lines = config.readLines()
    val entries = lines.filter { it.startsWith("app.classpath=") }
    if (entries == listOf(CLASS_PATH_LINE + CLASS_PATH_JAR)) return
    val names = entries.map { entry ->
        check(entry.startsWith(CLASS_PATH_LINE) && '/' !in entry.removePrefix(CLASS_PATH_LINE)) {
            "Not a jar of the application folder: $entry"
        }
        entry.removePrefix(CLASS_PATH_LINE)
    }
    check(names.isNotEmpty()) { "$config names no jars" }
    val manifest = Manifest().apply {
        mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
        // Relative URLs, so the application folder can be anywhere.
        mainAttributes[Attributes.Name.CLASS_PATH] = names.joinToString(" ") { URI(null, null, it, null).rawPath }
    }
    JarOutputStream(config.resolveSibling(CLASS_PATH_JAR).outputStream(), manifest).close()
    val first = lines.indexOf(entries.first())
    config.writeText(
        lines.mapIndexedNotNull { index, line ->
            when {
                index == first -> CLASS_PATH_LINE + CLASS_PATH_JAR
                line.startsWith("app.classpath=") -> null
                else -> line
            }
        }.joinToString("\n", postfix = "\n"),
    )
}

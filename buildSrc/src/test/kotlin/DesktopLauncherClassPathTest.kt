import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import java.util.jar.JarFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DesktopLauncherClassPathTest {
    private val folder: File = Files.createTempDirectory("skipi-launcher").toFile().apply { deleteOnExit() }

    private fun jar(name: String, vararg entries: Pair<String, ByteArray>) = folder.resolve(name).also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (path, bytes) -> zip.putNextEntry(ZipEntry(path)); zip.write(bytes); zip.closeEntry() }
        }
    }

    private fun config(vararg jars: String) = folder.resolve("SKIPI.cfg").also { file ->
        file.writeText(
            "[Application]\n" + "app.classpath=\$APPDIR/${jars.first()}\n" + "app.mainclass=app.Main\n" +
                jars.drop(1).joinToString("") { "app.classpath=\$APPDIR/$it\n" } +
                "\n[JavaOptions]\njava-options=-Xmx256m\n",
        )
    }

    @Test
    fun launcherGetsOneJarThatNamesTheOthersInTheSameOrder() {
        val names = (1..90).map { "library-with-a-long-name-$it-0123456789abcdef0123456789abcdef.jar" }
        names.forEach { jar(it) }
        val config = config(*names.toTypedArray())

        useClassPathJar(config)

        val lines = config.readLines()
        assertEquals(listOf("app.classpath=\$APPDIR/$CLASS_PATH_JAR"), lines.filter { it.startsWith("app.classpath=") })
        assertTrue("app.mainclass=app.Main" in lines && "java-options=-Xmx256m" in lines)
        // One pipe page: the launcher reads its start data with a single read().
        assertTrue(config.length() < 4096)
        JarFile(folder.resolve(CLASS_PATH_JAR)).use {
            assertEquals(names, it.manifest.mainAttributes.getValue("Class-Path").split(' '))
        }
    }

    @Test
    fun theFirstJarOnThePathStillWins() {
        jar("a one.jar", "who.txt" to "first".toByteArray())
        jar("two.jar", "who.txt" to "second".toByteArray(), "only.txt" to "two".toByteArray())
        useClassPathJar(config("a one.jar", "two.jar"))

        URLClassLoader(arrayOf(folder.resolve(CLASS_PATH_JAR).toURI().toURL()), null).use { loader ->
            assertEquals("first", loader.getResource("who.txt")!!.readText())
            assertEquals("two", loader.getResource("only.txt")!!.readText())
        }
    }

    @Test
    fun doingItTwiceChangesNothing() {
        jar("one.jar"); jar("two.jar")
        val config = config("one.jar", "two.jar")
        useClassPathJar(config)
        val once = config.readText()
        useClassPathJar(config)
        assertEquals(once, config.readText())
        JarFile(folder.resolve(CLASS_PATH_JAR)).use {
            assertEquals("one.jar two.jar", it.manifest.mainAttributes.getValue("Class-Path"))
        }
    }

    @Test
    fun aJarOutsideTheAppFolderIsRefused() {
        val config = folder.resolve("SKIPI.cfg").apply { writeText("app.classpath=/opt/other.jar\n") }
        assertFailsWith<IllegalStateException> { useClassPathJar(config) }
    }
}

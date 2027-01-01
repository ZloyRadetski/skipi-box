// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.gradle.api.tasks.testing.Test
import java.io.File
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.util.Properties

val skipiCoreSourceDirectory = rootProject.file("../skipi-core")
val isWindowsHost = System.getProperty("os.name").orEmpty().contains("windows", ignoreCase = true)
val isMacHost = System.getProperty("os.name").orEmpty().contains("mac", ignoreCase = true)
val isLinuxHost = System.getProperty("os.name").orEmpty().contains("linux", ignoreCase = true)
val desktopCoreLibraryName = when {
    isWindowsHost -> "skipicore.dll"
    isMacHost -> "libskipicore.dylib"
    else -> "libskipicore.so"
}
// The NaiveProxy network stack the Core loads from its own folder.
val desktopCronetLibraryName = when {
    isWindowsHost -> "libcronet.dll"
    isMacHost -> "libcronet.dylib"
    else -> "libcronet.so"
}

fun findDefaultDesktopCompiler(binaryName: String): String {
    val isWindows = System.getProperty("os.name").orEmpty().contains("windows", ignoreCase = true)
    if (isWindows) {
        val exe = if (binaryName.endsWith(".exe", ignoreCase = true)) binaryName else "$binaryName.exe"
        val candidates = listOf(
            File("C:/msys64/ucrt64/bin", exe),
            File("C:/msys64/mingw64/bin", exe),
        )
        candidates.firstOrNull { it.isFile }?.let { return it.absolutePath }
        val pathDirs = System.getenv("PATH").orEmpty().split(File.pathSeparatorChar)
        for (dir in pathDirs) {
            if (dir.isBlank()) continue
            val candidate = File(dir, exe)
            if (candidate.isFile) return candidate.absolutePath
        }
        return File("C:/msys64/ucrt64/bin", exe).absolutePath
    } else {
        val pathDirs = System.getenv("PATH").orEmpty().split(File.pathSeparatorChar)
        for (dir in pathDirs) {
            if (dir.isBlank()) continue
            val candidate = File(dir, binaryName)
            if (candidate.isFile && candidate.canExecute()) return candidate.absolutePath
        }
        val candidates = listOf(
            File("/usr/bin", binaryName),
            File("/usr/local/bin", binaryName),
        )
        candidates.firstOrNull { it.isFile && it.canExecute() }?.let { return it.absolutePath }
        return File("/usr/bin", binaryName).absolutePath
    }
}

val defaultDesktopCoreCompiler = findDefaultDesktopCompiler("gcc")
val defaultDesktopCoreCxxCompiler = findDefaultDesktopCompiler("g++")
val explicitDesktopCoreLibrary = providers.gradleProperty("skipiCoreDesktopLibrary")

val buildDesktopCore = tasks.register<BuildDesktopSkipiCoreTask>("buildDesktopCore") {
    coreSourceDirectory.set(skipiCoreSourceDirectory)
    coreSources.from(
        fileTree(skipiCoreSourceDirectory) {
            exclude(".git/**", "dist/**", "build/xray-overlay/**", "build/hev/**")
        },
    )
    goExecutable.set(providers.gradleProperty("skipiCoreDesktopGo").orElse("go"))
    cCompiler.set(
        providers.gradleProperty("skipiCoreDesktopCc")
            .orElse(defaultDesktopCoreCompiler),
    )
    cxxCompiler.set(
        providers.gradleProperty("skipiCoreDesktopCxx")
            .orElse(defaultDesktopCoreCxxCompiler),
    )
    // The sibling checkout is a read-only source dependency; keep generated binaries in this repo.
    outputLibrary.set(layout.buildDirectory.file("native/skipi-core/$desktopCoreLibraryName"))
    outputCronetLibrary.set(layout.buildDirectory.file("native/skipi-core/$desktopCronetLibraryName"))
    onlyIf { !explicitDesktopCoreLibrary.isPresent }
}

// Compose packages app resources from <root>/common and platform-specific
// subdirectories. Keep the Core runtime in common so the same task layout can
// stage both the Windows DLL and the Linux shared library.
val desktopCoreResourcesRoot = layout.buildDirectory.dir("generated/skipi-core-resources")
val desktopCoreRuntime = desktopCoreResourcesRoot.map { root -> root.dir("common") }

val prepareDesktopCoreRuntime = tasks.register<PrepareDesktopCoreRuntimeTask>("prepareDesktopCoreRuntime") {
    coreVersion.set(ProjectConfig.SKIPI_CORE_VERSION)
    coreLibraryPath.set(
        explicitDesktopCoreLibrary.orElse(
            buildDesktopCore.flatMap { task -> task.outputLibrary }.map { file -> file.asFile.absolutePath },
        ),
    )
    coreLibraryFile.set(layout.file(coreLibraryPath.map(::File)))
    cronetLibraryName.set(desktopCronetLibraryName)
    cronetLibraryFile.from(coreLibraryPath.map { path -> File(File(path).parentFile, desktopCronetLibraryName) })
    coreLicensePath.set(rootProject.file("../skipi-core/LICENSE").absolutePath)
    outputLibraryName.set(desktopCoreLibraryName)
    xrayVersion.set(ProjectConfig.XRAY_CORE_VERSION)
    expectedGeoArchiveSha256.set("911102b2e68f91e38c44a54081657c25c586a1f4119a809b68e24c2e382a369d")
    outputDirectory.set(desktopCoreRuntime)
}

plugins {
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    implementation(project(":shared:core"))
    implementation(project(":shared:yaml-jvm"))
    implementation(project(":shared:app"))
    implementation(project(":shared:ui"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.zxing.core)
    implementation(libs.dbus.java.core)
    implementation(libs.dbus.java.transport.native.unixsocket)
    testImplementation(kotlin("test"))
    @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
    testImplementation(compose.uiTest)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}

// Fonts, geo files and the direct-CIDR lists are bundled from shared/bundled, the one place Android reads them from too.
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    mustRunAfter(rootProject.tasks.named("updateResourceFileAssets"))
    from(rootProject.file("shared/bundled")) {
        include("font/*.ttf", "geo/**", "xray/**")
    }
}

// jpackage rejects a macOS bundle version whose first number is 0, so 0.5.0 is bundled as 1.5.0.
val macPackageVersion = ProjectConfig.VERSION_NAME.split(".").let { parts ->
    if (parts.size == 3 && parts[0] == "0") "1.${parts[1]}.${parts[2]}" else ProjectConfig.VERSION_NAME
}

// Windows Installer compares only major.minor.build, and every build of one x.y.z (0.5.0-rc.8, 0.5.0-rc.9, 0.5.0)
// carries the same name, so a new MSI looked like the version already installed and never upgraded it. The commit
// count is the build number: it only grows, and fits the 65535 the format allows.
//
// Building again without a new commit (a local MSI of uncommitted changes) gave the installed version's number, and
// Windows Installer refuses a package with the same version and product code ("another version of this product is
// already installed"). A local MSI build therefore never reuses a build number: the last one is kept in
// local.properties (not in git) and the next is at least one above it. CI builds start from a clean checkout and
// use the commit count as before.
val windowsBuildNumber: Int = run {
    val commitCount = getGitVersionCode().coerceIn(0, 65535)
    val buildsMsi = gradle.startParameter.taskNames.any { name -> name.substringAfterLast(':').lowercase() in setOf("packagemsi", "packagereleasemsi") }
    if (System.getenv("CI") != null || !buildsMsi) return@run commitCount
    val file = rootProject.file("local.properties")
    val localProps = Properties().apply { if (file.isFile) file.inputStream().use(::load) }
    val last = localProps.getProperty("skipi.lastMsiBuildNumber")?.toIntOrNull() ?: 0
    val next = maxOf(commitCount, last + 1).coerceAtMost(65535)
    localProps.setProperty("skipi.lastMsiBuildNumber", next.toString())
    file.outputStream().use { localProps.store(it, null) }
    next
}
val windowsPackageVersion = ProjectConfig.VERSION_NAME.split(".").let { parts ->
    "${parts[0]}.${parts[1]}.$windowsBuildNumber"
}

// The MSI closes a running SKIPI (and its hev tunnel process) by itself instead of failing on files in use. jpackage
// cannot add custom actions, so the finished package is edited (see the script for what is added and why).
if (isWindowsHost) {
    tasks.matching { task -> task.name == "packageMsi" || task.name == "packageReleaseMsi" }.configureEach {
        val binaries = if (name == "packageReleaseMsi") "main-release" else "main"
        doLast {
            val msi = layout.buildDirectory.dir("compose/binaries/$binaries/msi").get().asFile
                .listFiles { file -> file.extension == "msi" && windowsPackageVersion in file.name }
                ?.singleOrNull() ?: error("packageMsi produced no MSI for $windowsPackageVersion")
            val script = file("packaging/windows/patch-msi-close-app.ps1")
            val process = ProcessBuilder(
                "powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                "-File", script.absolutePath, "-Msi", msi.absolutePath,
            ).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            check(process.waitFor() == 0) { "Patching ${msi.name} failed: $output" }
        }
    }
}

// ProGuard needs the JDK's classes to know what the app's code extends and calls. Compose reads them from the JDK's
// jmods folder, but JDKs from 24 on come without one (JEP 493), and ProGuard then found not even java.lang.Object. The
// modules the app can reach are extracted from the JDK's own image (lib/modules) and handed to it as library classes.
val proguardJdkLibrary = layout.buildDirectory.dir("proguard/jdk-library")
val proguardJdkLibraryConfig = layout.buildDirectory.file("proguard/jdk-library.pro")
val extractProguardJdkLibrary = tasks.register<Exec>("extractProguardJdkLibrary") {
    val javaHome = File(System.getProperty("java.home"))
    val output = proguardJdkLibrary.get().asFile
    val config = proguardJdkLibraryConfig.get().asFile
    inputs.property("javaHome", javaHome.absolutePath)
    outputs.dir(output)
    outputs.file(config)
    doFirst {
        output.deleteRecursively()
        output.mkdirs()
    }
    executable = File(javaHome, "bin/jimage" + if (isWindowsHost) ".exe" else "").absolutePath
    args(
        "extract", "--dir", output.absolutePath,
        "--include",
        "regex:/(java\\.[^/]+|jdk\\.(unsupported|unsupported\\.desktop|net|security\\.auth|management|accessibility|crypto\\.ec|xml\\.dom|httpserver|jsobject))/.*",
        File(javaHome, "lib/modules").absolutePath,
    )
    doLast {
        val modules = output.listFiles { file -> file.isDirectory }.orEmpty().sortedBy { it.name }
        check(modules.any { it.name == "java.base" }) { "jimage extracted no java.base from $javaHome" }
        config.writeText(modules.joinToString("\n", postfix = "\n") { module ->
            "-libraryjars '${module.absolutePath.replace("\\", "/")}'(**.class)"
        })
    }
}
tasks.matching { it.name.startsWith("proguard") && it.name.endsWith("Jars") }.configureEach {
    dependsOn(extractProguardJdkLibrary)
}

compose.desktop {
    application {
        mainClass = "app.skipi.desktop.MainKt"
        jvmArgs += "--enable-native-access=ALL-UNNAMED"
        // glibc keeps freed native memory in per-thread arenas (C2 compiler, IO and render threads come and go),
        // which held hundreds of MB of RSS; trimming once a minute gives it back. glibc only, so not on Windows.
        if (isLinuxHost) jvmArgs += "-XX:TrimNativeHeapInterval=60000"
        // No application class-data archive (-XX:+AutoCreateSharedArchive): with one the window came in 1.2 s instead
        // of 1.7 s, but every start without one ran in the JVM's recording mode and took 12-14 s (reading the signed
        // bcprov jar's manifest alone took 3.7 s), and only a normal exit wrote it. SKIPI started at login is ended by
        // the Windows shutdown, so the archive never came and every start was slow, again after each update. The JDK's
        // own archive (createRuntimeImage below) is kept. The app deletes the old archive (removeLegacyClassArchive).
        // The UI and its services use ~40 MB of Java heap. G1 spends ~65 MB of native memory on its own bookkeeping
        // however small the heap is (the serial collector: 0.2 MB, ~100 MB less resident in all), so use the serial
        // one and cap the heap. It keeps what a burst made it commit until a full collection, so the app runs one
        // after the start and then while the window is away (DesktopHeapTrim); without ShrinkHeapInSteps that collection
        // gives all of it back (a 200 MB burst: 225 -> 7 MB).
        jvmArgs += listOf(
            // The live data is ~40 MB; a burst (a large subscription, a backup) still has six times that.
            "-Xmx256m",
            "-XX:+UseSerialGC",
            "-XX:-ShrinkHeapInSteps",
            "-XX:MinHeapFreeRatio=10",
            "-XX:MaxHeapFreeRatio=30",
            // A small young generation: the interface makes little garbage at a time, and the serial collector
            // sized it from the heap and kept it committed. Measured on an isolated copy: 8-12 MB less private
            // working set, no visible pauses.
            "-Xmn8m",
            // Survivor spaces of 2 MB instead of 0.8: what the last few frames keep alive has to fit, or it moves to the
            // old generation and its dead Skia wrappers hold their native memory until a full collection. Resizing a
            // 2560x1440 window for 15 s took the native heap from ~35 to 124 MB; with this to 50 MB.
            "-XX:SurvivorRatio=2",
            // The app loads ~80 MB of class metadata; the default threshold ran three full collections while starting.
            "-XX:MetaspaceSize=96m",
            // Only the quick compiler: C2 spent ~3.5 of the ~6.5 CPU seconds a start took compiling code the interface
            // runs a handful of times, and its arenas and code ~27 MB of private memory. The window comes as soon, the
            // app is a UI over the Go core, which does the heavy work.
            "-XX:TieredStopAtLevel=1",
            // One compiler thread is enough for the quick compiler, and its code fits in 32 MB (it used 32-52 MB of a
            // 240 MB reservation, kept in memory once compiled).
            "-XX:CICompilerCount=1",
            "-XX:ReservedCodeCacheSize=32m",
            // 8-byte object headers instead of 12-16: the same data in a smaller heap (JDK 24+). With them the JVM
            // takes the runtime's classes_coh.jsa, not classes.jsa (createRuntimeImage below makes that one).
            "-XX:+UseCompactObjectHeaders",
            // The JDK class archive is mapped where it was made, not moved: moving it rewrites its pointers, which
            // turned 12 MB of the file's pages into private memory. Only if that address is taken does it move.
            "-XX:+UnlockDiagnosticVMOptions",
            "-XX:ArchiveRelocationMode=0",
            // Server lists, rules and settings repeat many strings; the collector keeps one copy of each.
            "-XX:+UseStringDeduplication",
            // ~110 threads, mostly waiting: none needs the 1 MB default stack.
            "-Xss512k",
            // Windows AWT fills the drawing canvas with the background colour before every repaint (WM_ERASEBKGND),
            // and Skia draws its frame only after that: while resizing, the window flashed the plain background
            // colour. Without the fill the previous frame stays until the next one is drawn. (The JDK erases by
            // default; sun.awt.erasebackgroundonresize only adds an erase back, it cannot remove one.) Ignored
            // elsewhere.
            "-Dsun.awt.noerasebackground=true",
        )
        // The renderer is not set here: the app reads the user's choice (Settings > General > Graphics acceleration,
        // a file in the local data folder) at the start of main() and sets Skiko's and Java2D's properties itself
        // (DesktopGraphicsAcceleration.kt). Without a choice every system draws with the graphics card (the software renderer flickers on Windows). Measured on one isolated image before the segment heap and the native collection (idle private bytes / peak in a 5 s SetWindowPos drag / 10 s later):
        //   SOFTWARE_FAST + erase  ~165 / 630 / 240-300 MB   (maximize and restore repaint fully)
        //   OPENGL                 ~230 / 865 / 445-490 MB
        //   DIRECT3D (default)     ~410 / 430 / 410 MB
        // A -D here would win over the user's choice, so none may be added for the renderer.

        // The release tasks of every system (createReleaseDistributable, packageReleaseMsi, packageReleaseDeb,
        // packageReleaseRpm, packageReleaseDmg) run ProGuard first: unused code is removed, the rest optimized and
        // renamed. compose-desktop.pro lists what must keep its name; the mapping goes to build/proguard/mapping.txt.
        buildTypes.release.proguard {
            version.set("7.10.0")
            configurationFiles.from(project.file("compose-desktop.pro"), proguardJdkLibraryConfig)
            obfuscate.set(true)
            optimize.set(true)
        }

        nativeDistributions {
            appResourcesRootDir.set(desktopCoreResourcesRoot)
            modules("java.net.http", "jdk.net", "jdk.security.auth")
            // Installers: MSI on Windows, deb and rpm on Linux (the AppImage is made from the app image by
            // packaging/linux/build-appimage.sh), dmg on macOS. The portable images come from createDistributable.
            targetFormats(
                *when {
                    isMacHost -> arrayOf(TargetFormat.Dmg)
                    isLinuxHost -> arrayOf(TargetFormat.Deb, TargetFormat.Rpm)
                    else -> arrayOf(TargetFormat.Msi)
                },
            )
            packageName = ProjectConfig.PROJECT_NAME
            packageVersion = ProjectConfig.VERSION_NAME
            description = "SKIPI desktop proxy client"
            vendor = "Radetski"
            windows {
                packageVersion = windowsPackageVersion
                iconFile.set(project.file("packaging/icons/skipi.ico"))
                menu = true
                menuGroup = ProjectConfig.PROJECT_NAME
                shortcut = true
                dirChooser = true
                // TUN needs administrator rights, so SKIPI is installed for the whole machine.
                perUserInstall = false
                // Fixed forever: it is what lets a new MSI upgrade the installed one instead of installing beside it.
                upgradeUuid = "251111c2-8358-4a5a-b610-e328755aef03"
            }
            linux {
                iconFile.set(project.file("packaging/icons/skipi.png"))
                shortcut = true
                menuGroup = "Network"
                appCategory = "Network"
                // jpackage rejects --linux-rpm-license-type for a deb and --linux-deb-maintainer for an rpm, so each
                // option is only passed to its own package type (-PskipiPackageRpm=true selects the rpm); Compose adds
                // both options to every Linux package type otherwise.
                if (providers.gradleProperty("skipiPackageRpm").orNull == "true") {
                    rpmLicenseType = "GPL-3.0-only"
                } else {
                    debMaintainer = "Radetski <extendamailduck@duck.com>"
                }
            }
            macOS {
                iconFile.set(project.file("packaging/icons/skipi.icns"))
                bundleID = "app.skipi.desktop"
                dockName = ProjectConfig.PROJECT_NAME
                packageVersion = macPackageVersion
                // Windows and Linux are registered by the app at start; macOS reads the scheme from the bundle.
                infoPlist {
                    extraKeysRawXml = """
                        <key>CFBundleURLTypes</key>
                        <array>
                          <dict>
                            <key>CFBundleURLName</key>
                            <string>app.skipi.desktop</string>
                            <key>CFBundleURLSchemes</key>
                            <array>
                              <string>skipi</string>
                            </array>
                          </dict>
                        </array>
                    """.trimIndent()
                }
            }
        }
    }
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(
        buildDesktopCore,
        prepareDesktopCoreRuntime,
    )
}

prepareDesktopCoreRuntime.configure {
    dependsOn(buildDesktopCore)
}

tasks.withType<Test>().configureEach {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // The app's default paths (logs, settings, libraries) hang off the home directory; a test run gets
    // its own so it never writes into the user's ~/SKIPI (or %APPDATA%\SKIPI).
    val testHome = layout.buildDirectory.dir("test-home").get().asFile
    doFirst { testHome.mkdirs() }
    systemProperty("user.home", testHome.absolutePath)
    environment("APPDATA", testHome.absolutePath)
}

// A jlinked runtime ships without a class-data-sharing archive, so every start loaded and verified the JDK's classes
// from scratch. The JDK's own archive is made here, right after the runtime image, so the portable image and the
// installers (which all take that runtime) carry it; it does not depend on file dates. It holds every JDK class the
// window loads (cds/jdk.classlist), not only the JDK's default list: class metadata in the archive is a file the
// system can share and drop, in metaspace it is private memory. Measured on an isolated copy of the Windows app after
// going through the pages: 180 -> 160 MB of private working set, and the window came sooner. There is no archive of the
// application's own classes (see the launcher options above): the JVM refuses one whose jar dates differ from the
// ones it recorded, and an installer rewrites file dates (a cabinet keeps two-second local time), so one made at build
// time never matched what was installed, and one made on the user's machine made every start before it slow.
//
// The list was recorded on Windows, so the window's own system classes there (sun.awt.windows) are in it and macOS's
// (sun.lwawt.macosx, Metal, Aqua) and Linux's (sun.awt.X11, XRender, GTK) are not. Each build adds every class of its
// system's windowing, drawing and file packages, read from the JDK that made the runtime, so the archive holds them on
// every system. An archived class the app never loads costs file size only, not memory: its pages are never touched.
val systemClassPackages = listOf(
    // Every system's shared windowing, font and file code; the system's own classes in them differ per JDK.
    "java.desktop/sun/awt", "java.desktop/sun/font", "java.desktop/sun/java2d/opengl",
    "java.base/java/io", "java.base/sun/nio/fs", "java.base/sun/nio/ch", "java.base/jdk/internal/foreign/abi/**",
) + when {
    isMacHost -> listOf(
        "java.desktop/sun/lwawt/**", "java.desktop/sun/java2d/metal", "java.desktop/com/apple/**",
    )
    isLinuxHost -> listOf(
        "java.desktop/sun/awt/X11/**", "java.desktop/sun/java2d/xr", "java.desktop/sun/java2d/x11",
        "java.desktop/com/sun/java/swing/plaf/gtk/**",
    )
    else -> listOf(
        "java.desktop/sun/awt/windows", "java.desktop/sun/java2d/windows", "java.desktop/sun/java2d/d3d",
        "java.desktop/com/sun/java/swing/plaf/windows/**",
    )
}

// The classes of the packages ("module/path"; a trailing two-star segment takes the subpackages too) in the JDK
// running the build.
fun jdkClassesOf(packages: List<String>): List<String> {
    val modules = FileSystems.getFileSystem(URI.create("jrt:/")).getPath("/modules")
    return packages.flatMap { entry ->
        val deep = entry.endsWith("/**")
        val folder = modules.resolve(entry.removeSuffix("/**"))
        if (!Files.isDirectory(folder)) return@flatMap emptyList()
        Files.walk(folder, if (deep) Int.MAX_VALUE else 1).use { paths ->
            paths.map { it.toString() }
                .filter { it.endsWith(".class") && !it.endsWith("module-info.class") }
                .map { it.removePrefix("/modules/").substringAfter('/').removeSuffix(".class") }
                .toList()
        }
    }.distinct().sorted()
}

tasks.matching { it.name == "createRuntimeImage" }.configureEach {
    val runtime = layout.buildDirectory.dir("compose/tmp/main/runtime")
    val jdkClassList = layout.projectDirectory.file("cds/jdk.classlist")
    inputs.file(jdkClassList)
    inputs.property("systemClassPackages", systemClassPackages)
    doLast {
        val directory = runtime.get().asFile
        val classList = temporaryDir.resolve("jdk.classlist")
        // The runtime is made with --strip-native-commands, so it has no java launcher of its own. The JDK that
        // made it (the one running Gradle, the plugin's default) lends its launcher for the dump and takes it back.
        val launcherName = if (isWindowsHost) "java.exe" else "java"
        val borrowed = directory.resolve("bin/$launcherName")
        File(System.getProperty("java.home"), "bin/$launcherName").copyTo(borrowed, overwrite = true)
        // A copy does not keep the launcher's execute bit on Linux and macOS.
        check(borrowed.setExecutable(true)) { "Cannot make $borrowed executable" }
        try {
            // Only the JDK's lines: a recording also lists the app's classes, which this archive cannot hold.
            val jdkLine = Regex("^(@lambda-form-invoker |@lambda-proxy (java|javax|jdk|sun|com/sun)/|(java|javax|jdk|sun|com/sun)/)")
            val recorded = jdkClassList.asFile.readLines()
                .filter { jdkLine.containsMatchIn(it) }
                .map { if (it.startsWith("@")) it else it.substringBefore(' ') }
            // The system's own classes go after the recording, so the classes the window loads stay together.
            val system = jdkClassesOf(systemClassPackages)
            check(system.isNotEmpty()) { "Found no classes of ${systemClassPackages.first()} in the JDK" }
            classList.writeText((recorded + (system - recorded.toSet())).joinToString("\n", postfix = "\n"))
            // The launcher runs with compact object headers, and the JVM looks for this archive under its own name.
            val process = ProcessBuilder(
                borrowed.absolutePath,
                "-XX:+UseCompactObjectHeaders",
                "-Xshare:dump",
                "-XX:SharedClassListFile=${classList.absolutePath}",
            )
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.readBytes().decodeToString()
            val server = directory.resolve(if (isWindowsHost) "bin/server" else "lib/server")
            check(process.waitFor() == 0 && server.resolve("classes_coh.jsa").isFile) {
                "The JDK class-data-sharing archive was not written: $output"
            }
            // The archive for the default headers would only be dead weight in every package.
            server.resolve("classes.jsa").delete()
        } finally {
            borrowed.delete()
            classList.delete()
        }
    }
}

// jpackage's Linux launcher crashes now and then at start when its class path is long: it gets one jar that names the
// others (useClassPathJar). For the portable image and the AppImage made from it; jpackage writes the launcher of the
// deb and the rpm itself.
tasks.matching { it.name == "createReleaseDistributable" && isLinuxHost }.configureEach {
    val image = layout.buildDirectory.dir("compose/binaries/main-release/app/${ProjectConfig.PROJECT_NAME}")
    doLast { useClassPathJar(image.get().file("lib/app/${ProjectConfig.PROJECT_NAME}.cfg").asFile) }
}

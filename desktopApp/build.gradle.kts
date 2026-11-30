// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.gradle.api.tasks.testing.Test
import java.io.File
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
    expectedGeoArchiveSha256.set("1262522266337b824f07beb8e1375786b437683b3890105469088f8e17e0a69d")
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
    val buildsMsi = gradle.startParameter.taskNames.any { name -> name.substringAfterLast(':').equals("packageMsi", ignoreCase = true) }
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
    tasks.matching { task -> task.name == "packageMsi" }.configureEach {
        doLast {
            val msi = layout.buildDirectory.dir("compose/binaries/main/msi").get().asFile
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

compose.desktop {
    application {
        mainClass = "app.skipi.desktop.MainKt"
        jvmArgs += "--enable-native-access=ALL-UNNAMED"
        // glibc keeps freed native memory in per-thread arenas (C2 compiler, IO and render threads come and go),
        // which held hundreds of MB of RSS; trimming once a minute gives it back. glibc only, so not on Windows.
        if (isLinuxHost) jvmArgs += "-XX:TrimNativeHeapInterval=60000"
        // The first normal exit on the machine writes the application's class-data-sharing archive, and every later
        // start reads it (see the note at createRuntimeImage). It goes to the user's own folder: next to the jars, under
        // Program Files, a normal user cannot write, so the archive was never made and a start took 12 s instead of
        // 1.4 s. The launcher expands $LOCALAPPDATA; the app creates the folder (ensureClassArchiveFolder), the JVM
        // does not. The JVM never rewrites a stale archive (new jars after an update), so the app deletes it
        // (dropStaleClassArchive) and the exit after the next start writes a new one.
        if (isWindowsHost) jvmArgs += listOf("-XX:+AutoCreateSharedArchive", "-XX:SharedArchiveFile=\$LOCALAPPDATA/SKIPI/skipi.jsa")
        // The UI and its services use ~40 MB of Java heap. G1 spends ~65 MB of native memory on its own bookkeeping
        // however small the heap is (the serial collector: 0.2 MB, ~100 MB less resident in all), so use the serial
        // one and cap the heap. It keeps what a burst made it commit until a full collection, so the app runs one
        // after the start and then while the window is away (DesktopHeapTrim); without ShrinkHeapInSteps that collection
        // gives all of it back (a 200 MB burst: 225 -> 7 MB).
        jvmArgs += listOf(
            "-Xmx512m",
            "-XX:+UseSerialGC",
            "-XX:-ShrinkHeapInSteps",
            "-XX:MinHeapFreeRatio=10",
            "-XX:MaxHeapFreeRatio=30",
            // The app loads ~80 MB of class metadata; the default threshold ran three full collections while starting.
            "-XX:MetaspaceSize=96m",
        )
        // The renderer is not set here: the app reads the user's choice (Settings > General > Graphics acceleration,
        // a file in the local data folder) at the start of main() and sets Skiko's and Java2D's properties itself
        // (DesktopGraphicsAcceleration.kt). Without a choice every system draws with the graphics card. Measured on one isolated image (idle private bytes / peak in a 5 s SetWindowPos drag / 10 s later):
        //   SOFTWARE_FAST + erase  ~165 / 630 / 240-300 MB   (maximize and restore repaint fully)
        //   OPENGL                 ~230 / 865 / 445-490 MB
        //   DIRECT3D (default)     ~410 / 430 / 410 MB
        // A -D here would win over the user's choice, so none may be added for the renderer.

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
// installers (which all take that runtime) carry it; it does not depend on file dates. The application's own
// archive is made by the first start on the user's machine (-XX:+AutoCreateSharedArchive in the launcher options):
// the JVM refuses an archive whose jar dates differ from the ones it recorded, and an installer rewrites file dates
// (a cabinet keeps two-second local time), so one made at build time never matched what was installed.
tasks.matching { it.name == "createRuntimeImage" }.configureEach {
    val runtime = layout.buildDirectory.dir("compose/tmp/main/runtime")
    doLast {
        val directory = runtime.get().asFile
        // The runtime is made with --strip-native-commands, so it has no java launcher of its own. The JDK that
        // made it (the one running Gradle, the plugin's default) lends its launcher for the dump and takes it back.
        val launcherName = if (isWindowsHost) "java.exe" else "java"
        val borrowed = directory.resolve("bin/$launcherName")
        File(System.getProperty("java.home"), "bin/$launcherName").copyTo(borrowed, overwrite = true)
        // A copy does not keep the launcher's execute bit on Linux and macOS.
        check(borrowed.setExecutable(true)) { "Cannot make $borrowed executable" }
        try {
            val process = ProcessBuilder(borrowed.absolutePath, "-Xshare:dump")
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.readBytes().decodeToString()
            val archive = directory.resolve(if (isWindowsHost) "bin/server/classes.jsa" else "lib/server/classes.jsa")
            check(process.waitFor() == 0 && archive.isFile) { "The JDK class-data-sharing archive was not written: $output" }
        } finally {
            borrowed.delete()
        }
    }
}

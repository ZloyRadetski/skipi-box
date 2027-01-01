// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

object ProjectConfig {
    const val JVM_VERSION = 26
    const val PROJECT_NAME = "SKIPI"
    const val VERSION_NAME = "0.5.4"
    const val PACKAGE_NAME = "com.radetski.skipi"
    const val XRAY_CORE_VERSION = "v26.12.31"
    const val SKIPI_CORE_VERSION = "v1.7.0"
    // Shown in About; the hev SKIPI Core ships (its scripts/package-hev-windows.sh pins the same version).
    const val HEV_SOCKS5_TUNNEL_VERSION = "2.20.0"
    const val TARGET_SDK = 37
    const val MIN_SDK = 24
    val SUPPORTED_ANDROID_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
}

fun org.gradle.api.Project.getGitVersionCode(): Int {
    return providers.exec {
        commandLine("git", "rev-list", "--count", "HEAD")
    }.standardOutput.asText.get().trim().toInt()
}

abstract class GenerateProjectInfoTask : DefaultTask() {
    @get:Input
    abstract val packageName: Property<String>

    @get:Input
    abstract val projectName: Property<String>

    @get:Input
    abstract val versionName: Property<String>

    @get:Input
    abstract val versionCode: Property<Int>

    @get:Input
    abstract val xrayCoreVersion: Property<String>

    @get:Input
    abstract val skipiCoreVersion: Property<String>

    @get:Input
    abstract val hevSocks5TunnelVersion: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val packagePath = packageName.get().replace('.', '/')
        val file = outputDirectory.file("$packagePath/ProjectInfo.kt").get().asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package ${packageName.get()}

            object ProjectInfo {
                const val PROJECT_NAME = "${projectName.get()}"
                const val VERSION_NAME = "${versionName.get()}"
                const val VERSION_CODE = ${versionCode.get()}
                const val XRAY_CORE_VERSION = "${xrayCoreVersion.get()}"
                const val SKIPI_CORE_VERSION = "${skipiCoreVersion.get()}"
                const val HEV_SOCKS5_TUNNEL_VERSION = "${hevSocks5TunnelVersion.get()}"
            }
            """.trimIndent(),
        )
    }
}

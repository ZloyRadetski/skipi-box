// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopSecurityProvidersTest {
    private val windowsDefaults = listOf(
        "SUN", "SunRsaSign", "SunEC", "SunJSSE", "SunJCE", "SunJGSS", "SunSASL", "XMLDSig", "SunPCSC",
        "JdkLDAP", "JdkSASL", "SunMSCAPI", "SunPKCS11",
    )

    // The modules of the app's own runtime (desktopApp/build.gradle.kts and what Compose adds).
    private val appRuntime = setOf(
        "java.base", "java.desktop", "java.naming", "java.security.jgss", "java.security.sasl", "java.net.http",
    )

    @Test
    fun providersWhoseModuleIsNotInTheRuntimeAreLeftOutInTheirOrder() {
        assertEquals(
            listOf("SUN", "SunRsaSign", "SunEC", "SunJSSE", "SunJCE", "SunJGSS", "SunSASL", "JdkLDAP"),
            providersInRuntime(windowsDefaults) { module -> module in appRuntime },
        )
    }

    @Test
    fun aFullJdkKeepsEveryProvider() {
        assertEquals(windowsDefaults, providersInRuntime(windowsDefaults) { true })
    }

    @Test
    fun providersBuiltIntoTheBaseModuleAndUnknownEntriesAreKept() {
        val configured = listOf(
            "SUN", "SunRsaSign", "SunEC", "SunJSSE", "SunJCE", "Apple",
            "org.example.CustomProvider", "SunPKCS11 \${java.home}/conf/security/sunpkcs11.cfg",
        )

        assertEquals(configured.dropLast(1), providersInRuntime(configured) { false })
    }
}

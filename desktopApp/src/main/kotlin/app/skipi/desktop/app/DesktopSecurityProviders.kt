// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import java.security.Security

/**
 * JDK security providers that are not built into java.base, by the module that holds them. The app's runtime is cut
 * down by jlink and holds only some of these modules.
 */
private val SecurityProviderModules = mapOf(
    "SunJGSS" to "java.security.jgss",
    "SunSASL" to "java.security.sasl",
    "XMLDSig" to "java.xml.crypto",
    "SunPCSC" to "java.smartcardio",
    "JdkLDAP" to "java.naming",
    "JdkSASL" to "jdk.security.jgss",
    "SunMSCAPI" to "jdk.crypto.mscapi",
    "SunPKCS11" to "jdk.crypto.cryptoki",
)

/**
 * The configured providers ([configured], in java.security order) whose module is in the runtime; an entry this does
 * not know is kept.
 */
internal fun providersInRuntime(configured: List<String>, hasModule: (String) -> Boolean): List<String> =
    configured.filter { entry ->
        val module = SecurityProviderModules[entry.trim().substringBefore(' ')]
        module == null || hasModule(module)
    }

/**
 * Leaves the providers the runtime does not hold out of the security configuration. Must run before anything uses
 * cryptography.
 *
 * The JDK looks up a provider it cannot find in its own modules by loading every provider on the class path, and the
 * BouncyCastle jar is one: about 850 classes and 0.3-0.4 s on the main thread at every start on Windows. There
 * the first local socket asks for an algorithm Windows does not have (NativePRNGNonBlocking), so every configured
 * provider is tried, the missing ones too. Those could not be used anyway. A failure changes nothing.
 */
internal fun dropSecurityProvidersMissingFromRuntime() {
    runCatching {
        val configured = generateSequence(1) { it + 1 }
            .map { index -> Security.getProperty("security.provider.$index") }
            .takeWhile { entry -> !entry.isNullOrEmpty() }
            .map { entry -> entry!! }
            .toList()
        val kept = providersInRuntime(configured) { module -> ModuleLayer.boot().findModule(module).isPresent }
        if (kept.size == configured.size) return
        kept.forEachIndexed { index, entry -> Security.setProperty("security.provider.${index + 1}", entry) }
        // An empty entry ends the list.
        Security.setProperty("security.provider.${kept.size + 1}", "")
    }
}

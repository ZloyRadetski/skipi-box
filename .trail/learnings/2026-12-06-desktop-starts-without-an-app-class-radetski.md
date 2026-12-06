---
title: "Desktop starts without an app class archive, and the runtime's missing security providers are left out"
author: Radetski
date: 2026-12-06
branch: refactor/shared-settings
cost: { minutes: 1, tokens: 1928 }
id: l-8f5ddf32
scope: repo
status: active
replaces: l-885f5fa9
src: agent
touches:
  - desktopApp/build.gradle.kts
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopClassArchive.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopSecurityProviders.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/Main.kt
---

## Decided
- No application class-data archive on Windows. Measured on an isolated copy of the installed app: window in ~1.2 s with an archive, ~1.7 s with none at all, 12-14 s while the JVM records one. The JVM records on every start until a normal exit writes the archive; SKIPI started at login is ended by the Windows shutdown, so it never got one and every start took 12+ s. The 0.5 s win is not worth that.
- The security providers whose module the jlinked runtime lacks are removed from the configuration at the very start of main. On Windows the first Unix-domain socket asks SecureRandom for NativePRNGNonBlocking, which no provider has, so every configured provider is tried; each missing one sends the JDK to ServiceLoader over the class path, which instantiates BouncyCastle (~850 classes, ~0.3-0.4 s on the main thread). Linux finds the algorithm in SUN at once, which is why it never showed there.

## Tried and ruled out
- JDK 26 AOT cache (-XX:AOTCacheOutput / -XX:AOTCache): ~0.5 s better on a full JDK, but on the app's jlinked runtime any JVM using the cache dies at start (InternalError in AppClassLoader <clinit>, even for java -version). It also needs a ~14 s training run and a java launcher the stripped runtime lacks.
- Rebuilding the JDK's base archive with --enable-native-access=ALL-UNNAMED (to keep the full module graph): no measurable gain.
- XML parsing at start is Compose's vectorResource, the same on Linux; left alone.

## Watch out
- Startup timing method that worked: copy Program Files\SKIPI to a scratch folder, run it with its own APPDATA/LOCALAPPDATA and JAVA_TOOL_OPTIONS=-Duser.home=<short path> (the instance socket path must stay short), poll for a main window title. Back up and restore HKCU\Software\Classes\skipi: every start re-registers skipi:// to the running copy.
- A process filter for killing test copies must match the command line, not just java.exe, or it hits Gradle and the IDE.
- -XX:LogClassLoadingCauseFor=<class> with -Xlog:class+load+cause prints the Java stack that loaded a class; that is how the BouncyCastle load was traced.

In the code: desktopApp/build.gradle.kts (launcher jvmArgs, createRuntimeImage still dumps the JDK archive), DesktopClassArchive.kt (removeLegacyClassArchive deletes skipi.jsa and skipi.jsa.build), DesktopSecurityProviders.kt (providersInRuntime, dropSecurityProvidersMissingFromRuntime; an empty security.provider.N ends the list).

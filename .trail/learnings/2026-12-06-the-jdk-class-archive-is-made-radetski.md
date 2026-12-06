---
title: "The JDK class archive is made for compact object headers, holds every JDK class the window loads, and is mapped without relocation"
author: Radetski
date: 2026-12-06
branch: refactor/shared-settings
cost: { minutes: 181, tokens: 789793 }
id: l-50858121
scope: repo
status: active
src: agent
touches:
  - buildSrc/src/main/kotlin/BuildConfig.kt
  - buildSrc/src/main/kotlin/PrepareDesktopCoreRuntimeTask.kt
  - ".github/workflows/skipi-version-platform.yml"
  - desktopApp/build.gradle.kts
  - desktopApp/compose-desktop.pro
  - desktopApp/packaging/linux/build-appimage.sh
  - desktopApp/packaging/windows/patch-msi-close-app.ps1
  - desktopApp/src/main/kotlin/app/skipi/desktop/Main.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopAppBackground.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopGraphicsAcceleration.kt
---

## Decided
- With -XX:+UseCompactObjectHeaders the JVM only looks for classes_coh.jsa. The build dumped classes.jsa, so from the moment compact headers were turned on no class archive loaded at all and every JDK class sat in private metaspace (jcmd VM.cds said "base CDS archive is not loaded"). The build now dumps with compact headers and drops classes.jsa.
- The archive holds every JDK class the window loads (a recorded class list, JDK lines only, including @lambda-form-invoker lines), not just the JDK's default ~1300. Metadata in the archive is file-backed and shareable; in metaspace it is private. Isolated copy after going through the pages: 180 -> 160 MB private working set; the window also came sooner (~1.2 s).
- ArchiveRelocationMode=0 (diagnostic): with the default relocation the JVM patches pointers in the mapped archive, which made 12 MB of it private and cancelled the saving.
- Software rendering is now the default on Windows and Linux (macOS keeps Metal), with Skiko's background erase off; black strips while resizing were accepted by the user, the colour flicker was not.

## Tried and ruled out
- App classes cannot go in this build-time archive: the JVM checks jar dates and the installer rewrites them. The runtime's modules image is only size-checked, so the JDK archive survives installation (checked by changing the dates).
- Kotlin lambdas as classes (-Xlambdas=class etc.): 3747 -> 1230 hidden classes but no metaspace change.
- -XX:CompileThresholdScaling=4: -5 MB of code cache, left out for slower warm-up.

## Watch out
- Classes a system or JDK version lacks are skipped with warnings; after a JDK bump re-record the list (-XX:DumpLoadedClassList while using the app) and drop it in as is, the build filters it.

In the code: desktopApp/cds/jdk.classlist; desktopApp/build.gradle.kts (createRuntimeImage doLast dump, launcher jvmArgs UnlockDiagnosticVMOptions + ArchiveRelocationMode=0, -Xmn8m); DesktopGraphicsAcceleration.kt (graphicsAccelerationDefault).

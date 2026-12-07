---
title: "Each system's build adds its own windowing classes to the JDK archive, because the recorded class list comes from Windows"
author: Radetski
date: 2026-12-07
branch: main
cost: { minutes: 31, tokens: 140801 }
id: l-47e950f7
scope: repo
status: active
src: agent
touches:
  - desktopApp/build.gradle.kts
  - desktopApp/cds/jdk.classlist
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopGraphicsAcceleration.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/app/DesktopGraphicsAccelerationTest.kt
  - build.gradle.kts
---

## Decided
The recorded list of JDK classes (desktopApp/cds/jdk.classlist) was made on Windows, so on macOS and Linux the window's own system classes (sun.lwawt.macosx, Metal, Aqua; sun.awt.X11, XRender, GTK) were missing from the archive. Each build now adds every class of its system's windowing, drawing and file packages, read from the JDK running the build (jrt:/), after the recorded lines. Software rendering is now the default on macOS too, as on Windows and Linux.

## Tried and ruled out
Recording a list per system: there is no macOS or Linux machine to record on, and a package sweep needs no upkeep.

## Watch out
A Kotlin comment that contains the text "/**" opens a nested comment. In the build script it silently swallowed the function and the whole createRuntimeImage block: the build succeeded with no archive at all. Check that runtime/bin/server (Windows) or lib/server holds classes_coh.jsa after changing that block.
Inside build.gradle.kts, a fully qualified java.nio... resolves java to the java extension; import the classes instead.
Measured on an isolated Windows copy, old archive against the larger one (35.9 -> 42.6 MB file): private working set the same within 2 MB, so classes that are never loaded cost no memory.

In the code: desktopApp/build.gradle.kts (systemClassPackages, jdkClassesOf, createRuntimeImage), DesktopGraphicsAcceleration.kt (graphicsAccelerationDefault).

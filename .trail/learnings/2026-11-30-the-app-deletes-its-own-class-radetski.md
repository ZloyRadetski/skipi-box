---
title: "The app deletes its own class archive after an update, because the JVM never rewrites a stale one"
author: Radetski
date: 2026-11-30
branch: perf/desktop-memory
cost: { minutes: 11, tokens: 77011 }
id: l-885f5fa9
scope: repo
status: active
src: agent
touches:
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopClassArchive.kt
---

## Decided
At start the instance that stays up deletes the class-data archive when the recorded Java runtime and class path differ from its own. That start runs without an archive; the next one writes it on exit.
Full heap collections after the start run only while the window is hidden or minimized, because each pauses the interface for tens of milliseconds.

## Tried and ruled out
- Relying on AutoCreateSharedArchive after an update: tried on JDK 26, an archive naming a removed jar is rejected on every start and never rewritten. Deleting it during a run does not rewrite it in that run either.
- A version number in the archive file name: local rebuilds keep the version while the jars change.
- Capping Skiko's graphics resource cache to save memory under Direct3D: 32M made no measurable difference. Hiding to the tray already frees the graphics memory.
- Pre-blurring the background photo for software rendering: runs with and without blur showed no clear saving (noisy measurement).

## Watch out
Closing the window hides it; it does not exit, so the archive is only written by a real exit.

In the code: dropStaleClassArchive, runDesktopHeapTrim isInBackground, -XX:MetaspaceSize=96m and skiko.gpu.resourceCacheLimit in desktopApp.

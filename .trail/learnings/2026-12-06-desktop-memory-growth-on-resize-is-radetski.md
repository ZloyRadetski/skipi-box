---
title: "Desktop memory growth on resize is native: Skia GPU cache, uncollected Skia wrappers and the classic Windows heap"
author: Radetski
date: 2026-12-06
branch: refactor/shared-settings
cost: { minutes: 46, tokens: 252823 }
id: l-5a1143b9
scope: repo
status: active
src: agent
touches:
  - shared/ui/src/desktopTest/kotlin/app/skipi/ui/anim/DecorativeMotionTest.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/app/DesktopNativeMemorySettleTest.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopNativeMemorySettle.kt
  - desktopApp/compose-desktop.pro
  - desktopApp/packaging/windows/patch-msi-close-app.ps1
---

## Decided
- Growth during resize and page switches is outside the JVM (NMT grew only ~23 MB while the process gained ~250 MB). It has three sources, each with its own fix:
  1. Skia's GPU resource cache, 256 MB by default: GPU-mapped (write-combined) memory went from 123 MB to 200-250 MB. It is capped at 16 MB through a system property. The gain is noisy, roughly 40-50 MB.
  2. Skia native objects are freed only when the Java collector finds their wrappers dead. The Java heap hardly grows, so no collection ran. A forced collection took 745 MB down to 653 MB. Now one System.gc runs after private bytes grow by 64 MB or more and input has paused for 3 s (at most once per 20 s).
  3. The classic NT heap keeps freed segments committed (64-86% zero bytes). The Segment Heap stayed ~80 MB lower (352-357 MB against 428-445 MB of non-GPU private memory). It is enabled by the MSI through the IFEO value FrontEndHeapDebugOptions=8, on SKIPI.exe's 64-bit component.
- Decorative animations stop (no frames) while the window is unfocused, minimized or hidden, and resume where they were.

## Tried and ruled out
- HeapCompact on the process heap: it gave nothing back.
- An external SKIPI.exe.manifest: Windows ignored it, apparently from a cached "no manifest" lookup. An embedded manifest (mt.exe) does work, but jpackage copies its own launcher into the MSI and has no manifest override, so an embedded one cannot be shipped.
- The software renderer: it also grows on resize (359 -> 650 MB), so it is not the fix.
- A 32 MB GPU cache cap: not clearly better than the default.

## Watch out
- Measure after a forced collection (jcmd GC.run), otherwise the numbers are noise.
- Split memory into write-combined and other private regions with a VirtualQueryEx scan.
- Automate resizing with SetWindowPos plus SWP_NOACTIVATE|SWP_NOZORDER on an isolated copy, never on the user's running app.
- Segment Heap check: the PEB ProcessHeap signature at +0x10 is DDEEDDEE for the Segment Heap and FFEEFFEE for the classic heap.

In the code:
- desktopApp/.../app/DesktopGraphicsAcceleration.kt: DesktopGpuResourceCacheLimit "16M" (skiko.gpu.resourceCacheLimit)
- desktopApp/.../app/DesktopNativeMemorySettle.kt: shouldSettleNativeMemory, runDesktopNativeMemorySettle, desktopDecorativeMotion
- shared/ui/.../anim/DecorativeClock.kt: LocalDecorativeMotion
- desktopApp/packaging/windows/patch-msi-close-app.ps1: Registry row SkipiSegmentHeap

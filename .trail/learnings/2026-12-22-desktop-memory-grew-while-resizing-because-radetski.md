---
title: Desktop memory grew while resizing because short-lived drawing objects were kept too long by a too small survivor space
author: Radetski
date: 2026-12-22
branch: main
cost: { minutes: 149, tokens: 1742543 }
id: l-3c92e65b
scope: repo
status: active
src: agent
touches:
  - desktopApp/build.gradle.kts
---

## Decided
The young generation keeps its small size, but its survivor spaces are larger. Every frame leaves small Java wrappers that own Skia native memory (mostly text paragraphs). They die within a few frames, but did not fit the survivor space, moved to the old generation and held native memory until a full collection. The settle step waits for a pause in input, so memory grew as long as the person kept resizing or scrolling.
Measured on isolated copies at 2560x1440, 20 s of resizing: native heap 38 -> 181 MB before, 37 -> 49 MB after; scrolling 21 -> 53 MB before, 35 -> 43 MB after.
The decoded country flag cache also got a limit below the number of bundled flags; before, it never dropped any (15 MB for all).
- After the collection that follows heavy drawing, the app calls malloc_trim itself on the next poll and only then reads the new baseline. The collection alone frees memory inside glibc, not to the system: under stress 36 MB was in use and 399 MB stayed resident until the once-a-minute trim.
- Growth of 128 MB is collected even while input keeps coming, at most every 5 s. Before, a moving mouse postponed the collection without any bound.
- All windows share one font resolver: a resolver per window loaded the fonts again each time the window was opened from the tray.

In the code: DesktopNativeMemorySettle.kt, Main.kt, DesktopVisualTheme.kt.
- The Linux release image gives the launcher one jar whose manifest names the other 84. jpackage's launcher takes its start data from a child process through a pipe with a single unchecked read(). With 85 jar paths that is 13 KB. A real crash dump (SIGSEGV in setenv, before Java starts) showed the end of that block all zeros: the read had returned only a part. The user just sees that SKIPI does not open. Under 4096 bytes the data comes in one piece.
- Growth that waits for a pause in input is collected from 32 MB, not 64. On a live desktop the 64 MB limit left ~250 MB standing for minutes where a collection gave ~230.
- The 32 MB limit stays, but it is a small gain: after a long session and a pause 214-219 MB private against 221-224 MB with 64 MB (two isolated copies each). It never fires after a short round of pages (22-27 MB growth). The live 280 -> 233 MB drop came from one much heavier moment.
- A balancer leaves out members that cannot run instead of failing the whole start. The core refuses an entire configuration for one server it cannot build, so one bad server in a large group broke the balancer.
- If the core still refuses a member, the start is repeated without that member. Our own checks cannot know everything the core rejects.
- Only one AmneziaWG tunnel stays in a balancer, because the core runs only one.
- Probing rests while no connection goes through the balancer. A round every 15 seconds over up to 16 servers was the largest periodic work found by reading the code; battery use was not measured.
- The last opened group is restored by the shared Home store once the groups arrive, not when the screen is built: Android loads its lists after the first frame, so a group picked at build time was always the first one.

## Tried and ruled out
- A three times larger young generation: more memory (271 MB in total against 266), since garbage waits longer.
- Returning freed native memory every 10 s instead of 60 s: the peak stays, it only falls sooner.
- Country flag pictures as the main cause: ~1.6 MB were in use during the measurement.
- As levers for the idle baseline: SKIPI_GOGC=25 and MaxHeapFreeRatio=15 / MinHeapFreeRatio=5 changed nothing measurable.
- As causes of the native spike: frame rate, mass ping, starting the core, page browsing, glibc trim thresholds. The spike's signature (native arena ~180-200 MB, peak ~520-550 MB) appears when dead Skia wrappers are promoted to the old generation; -Xmn2m reproduces it, -Xmn8m does not.
- An archive of the app's own classes in the AppImage (it keeps jar dates, so the JVM accepts it, also from another mount point). It worked, but private memory fell 185 -> 168 MB while total resident memory rose 326 -> 343 MB, and the file grew 11.5 MB: the memory only changes its column. Dropped.
- With it: archiving every class of the jars was worse (171 MB private, 114 MB file). Used classes only, generated lambda lines, a Linux-recorded JDK list, and dumping with or without native access were all within noise.
- Blaming the ping for the repair: pinging only reorders the servers. Balancers that choose by latency keep the 16 fastest, so after a ping the bad server usually falls outside those 16 and the fault hides.
- Making the default probe interval longer: a dead server would then stay chosen longer under traffic.

## Watch out
- Changing the young generation size changes the survivor size too; the test forks a JVM with the packaged heap flags and fails if short-lived objects get promoted.
- Growth during a mass ping was not reproduced on its own.

In the code: desktopApp/build.gradle.kts (-Xmn8m, -XX:SurvivorRatio=2), DesktopYoungGenerationTest.kt, SkipiCountryFlagImage.kt (FLAG_CACHE_CAPACITY).
- A test copy of the app must run without the system D-Bus: the core raises a real TUN through NetworkManager, even from a separate network namespace.
- Desktop UI tests ask the desktop portal for the theme through Skiko; a dead portal hangs each call for 25 s and looks like a failing test. Use a private session bus.
- Peak RSS of two images is comparable only when both are equally present in the file cache (27 MB of false difference).
- Compare total memory of two images only when both are equally in the page cache: under /tmp (tmpfs) an older copy's pages are swapped out and it looks ~30 MB smaller. Copy both afresh first.
- The crash is rare and comes in bursts: 7 of 8000 starts in one run under load, 0 of 14400 in another. A run without crashes proves nothing; check the size of the launcher's read instead (gdb, catch syscall read).
- The deb and the rpm still have the long class path: jpackage writes their launcher itself.
- The kotlin-dsl plugin compiles SAM lambdas in buildSrc to classes, not invokedynamic.

In the code: buildSrc/src/main/kotlin/DesktopLauncherClassPath.kt (useClassPathJar, skipi-classpath.jar), createReleaseDistributable hook at the end of desktopApp/build.gradle.kts, NativeSettleGrowthBytes in DesktopNativeMemorySettle.kt. Tests: ./gradlew -p buildSrc test
- The ~45 MB that remain after a collection are not dead pictures. Native memory tracking: Java heap +9 MB, compiled code +8, class metadata +5.5, native heap about +18, mostly small holes between live blocks that malloc_trim cannot return. Collecting more often will not lower it.

In the code: NativeSettleGrowthBytes in DesktopNativeMemorySettle.kt
- Anything that polls the probe results keeps the probing awake.
- The probe changes are in the core, so the apps get them only with a rebuilt core.

In the code: XrayOutboundPlanner.usableMembers, XrayRefusedMember.kt, ProxyHomeStore lastGroupId, skipi-core patches/xray-observatory (GetObservation, waitUntilAsked).

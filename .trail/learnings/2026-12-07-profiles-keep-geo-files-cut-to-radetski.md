---
title: "Profiles keep geo files cut to the categories their rules read; full sources are shared, bundled ones read from the package"
author: Radetski
date: 2026-12-07
branch: main
cost: { minutes: 30, tokens: 257950 }
id: l-95425c91
scope: repo
status: active
src: agent
touches:
  - desktopApp/build.gradle.kts
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopGraphicsAcceleration.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/app/DesktopGraphicsAccelerationTest.kt
  - shared/ui/src/commonMain/kotlin/app/skipi/ui/diagnostics/checker/SkipiCheckerListsScreen.kt
  - shared/core/src/commonTest/kotlin/features/resources/geo/GeoReferencesTest.kt
  - shared/core/src/commonMain/kotlin/features/resources/geo/GeoReferences.kt
  - shared/core/src/desktopTest/kotlin/features/resources/geo/GeoDatFileTest.kt
  - shared/core/src/jvmMain/kotlin/features/resources/geo/GeoDatFile.kt
  - shared/core/src/desktopTest/kotlin/features/resources/geo/GeoSourceStoreTest.kt
  - shared/core/src/jvmMain/kotlin/features/resources/geo/GeoSourceStore.kt
---

## Decided
- A profile folder no longer holds full geo copies. geoip/geosite/cn-private are bound to a source (a preset's link, or a picked file) and cut to exactly the categories the core config reads right before every core start. RunetFreedom: 88 MB per profile became about 6 MB; the cut is about 1 s on a PC from the bundled xz, 2 ms when nothing changed.
- No core patch was needed: the core reads whatever geosite.dat/geoip.dat sit in the folder, and a cut file is the source's entries byte for byte.
- Full downloads are shared per link and kept gzip-compressed. gzip is 18 MB against xz's 14-17 MB for the 74 MB geosite, but it is built into Android/Java and much faster. A download identical to the bundled file is not kept, only the time it was checked.
- Each bundled geo file ships a .codes list (sha256 + categories), so rule checks and suggestions never unpack 74 MB to learn them.
- Rule checks and suggestions read the source's full category list, not the cut file's.

## Tried and ruled out
- Hardlinked profile folders or a core path-mapping call: not needed once files are cut per profile.

## Watch out
- DigestInputStream does not hash bytes that are skipped. The geo scanners skip whole categories, so the checksum came out wrong until reads replaced skips.
- The geo library is per xray folder, not one per process: tests and folder changes use different roots.
- Startup clean-up deletes the folders of profiles that are gone. It must run only once the profile list is loaded (Android awaits awaitReady) and with a non-empty list.
- Custom files stay whole: several can share a name and download side by side, and on Windows a file being read cannot be replaced.

In the code: shared/core jvmMain features/resources/geo (GeoLibrary, GeoSourceStore, GeoProfileFiles, GeoDatFile, GeoRuntime.prepareGeoFilesForCore), ResourceSnapshotFiles (bindGeoFile, adoptDownloaded), ResourceGeoHousekeeping.cleanUpGeoFiles, buildSrc UpdateResourceFileAssetsTask.writeGeoCodes, shared/bundled/geo/*/*.codes. Hooks: SkipiCoreRuntime.start, AndroidProxyLatencyTester, DesktopCoreController.start.

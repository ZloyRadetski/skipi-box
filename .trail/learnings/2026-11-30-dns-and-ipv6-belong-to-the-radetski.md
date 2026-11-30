---
title: "DNS and IPv6 belong to the traffic profile, so the old global fields stay out of the shared settings"
author: Radetski
date: 2026-11-30
branch: refactor/shared-settings
cost: { minutes: 29, tokens: 182414 }
id: l-f94b00ab
scope: repo
status: active
src: agent
touches:
  - desktopApp/build.gradle.kts
  - desktopApp/src/main/kotlin/app/skipi/desktop/Main.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopClassArchive.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopHeapTrim.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/app/DesktopClassArchiveTest.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/app/DesktopHeapTrimTest.kt
  - ".knowledge/README.md"
  - ".knowledge/facts/architecture-now.md"
  - ".knowledge/facts/duplicates.md"
  - ".knowledge/architecture-target.md"
---

## Decided
The global DNS, IPv6 and FakeDNS fields of the app state are not added to the shared settings model. DNS and IPv6 are chosen per traffic profile.

## Tried and ruled out
- Treating them as ordinary user settings: a VPN start overwrites them with the active profile's values, and the shared DNS sheet that would edit them has no caller.

## Watch out
They are not dead data: they are the fallback when a profile leaves DNS empty, they are saved and backed up, and some paths (export, latency test) read the app state directly; which values reach those paths was not traced. Removing them needs a decision about existing users' saved values. Engine and tunnel DNS sections already in the shared model are overwritten by the profile the same way.

In the code: AppState.withActiveTrafficConfigApplied, TrafficConfigDnsInputs, DnsSettingsBottomSheet, TrafficConfigAndroidSettings.

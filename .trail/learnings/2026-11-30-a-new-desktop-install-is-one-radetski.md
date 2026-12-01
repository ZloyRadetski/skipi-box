---
title: "A new Desktop install is one with no data files at all, and only then gets the default traffic profile"
author: Radetski
date: 2026-11-30
branch: refactor/shared-settings
cost: { minutes: 17, tokens: 132972 }
id: l-6c8aced3
scope: repo
status: active
src: agent
touches:
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopOnboarding.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/app/DesktopVisualTheme.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/settings/DesktopApplicationRepositories.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/settings/DesktopSettingsLibrary.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/settings/DesktopSettingsPages.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/settings/DesktopThemeColorMode.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/app/DesktopOnboardingTest.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/app/DesktopSystemThemeTest.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/backup/DesktopBackupThemeTest.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/backup/DesktopEverySettingBackupTest.kt
---

## Decided
Desktop creates the Android default traffic profile only when none of the profile, settings, server and subscription files exists, and saves it immediately, because the next start already finds other files.

## Tried and ruled out
- Treating a missing profile file as a new install: existing users who never made a profile have no such file, and adding an active profile would change their routing, DNS and IPv6.

## Watch out
An active profile takes over routing, DNS and IPv6 from the global settings. The default one turns IPv6 on and uses its own DNS servers, so new installs tunnel differently from older ones. A new data file written during startup before profiles load would break the new-install detection.

In the code: DesktopConfigLibraries.loadFromDataFolder, newInstallLibrary, OtherDataFiles, DesktopDefaultProfileTest.

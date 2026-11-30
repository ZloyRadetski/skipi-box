---
title: "Desktop got the Android defaults and the system theme without changing existing users, through a version marker in the settings file"
author: Radetski
date: 2026-11-30
branch: refactor/shared-settings
cost: { minutes: 7, tokens: 596578 }
id: l-821b0e13
scope: repo
status: active
replaces: l-e19344cd
src: agent
touches:
  - desktopApp/src/test/kotlin/app/skipi/desktop/app/DesktopSystemThemeTest.kt
---

## Decided
Desktop follows Android's defaults for new installs, including the system theme. A settings file without the defaults version marker is older, and the loader fills in the previous defaults for keys it leaves out, because Desktop never writes values equal to a default. The marker is always written.

## Tried and ruled out
- Changing the defaults alone: existing users' settings would change by themselves.
- A marker set only for new installs or by a one-time migration: a settings reset would drop it and the old values would come back.
- Changing the expiry reminder defaults to Android's: Desktop stores these settings but sends no notifications.

## Watch out
Changing another Desktop default means recording the replaced value, and raising the version once the current one has shipped. An older build reads the system theme as Dark because unknown enum values are coerced. A default traffic profile is still missing on Desktop.

In the code: DesktopSettingsDefaultsVersion, DefaultsBeforeVersion1, keepingOlderDefaults, DesktopThemeMode.System, DesktopSettingsDefaultsTest, DesktopSystemThemeTest, SettingsFieldInventoryTest.

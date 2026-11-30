---
title: "Desktop got the Android defaults without changing existing users, through a version marker in the settings file"
author: Radetski
date: 2026-11-30
branch: refactor/shared-settings
cost: { minutes: 8, tokens: 46524 }
id: l-e19344cd
scope: repo
status: active
src: agent
touches:
  - desktopApp/src/test/kotlin/app/skipi/desktop/settings/DesktopSettingsDefaultsTest.kt
---

## Decided
Desktop follows Android's defaults for new installs. A settings file without the defaults version marker is older, and the loader fills in the previous defaults for keys it leaves out, because Desktop never writes values equal to a default. The marker is always written.

## Tried and ruled out
- Changing the defaults alone: existing users' settings would change by themselves.
- A marker set only for new installs or by a one-time migration: a settings reset would drop it and the old values would come back.
- Changing the expiry reminder defaults to Android's: Desktop stores these settings but sends no notifications.

## Watch out
Changing another Desktop default means raising the version and recording the replaced value. Fields still waiting: system theme (Desktop has no such mode), a default traffic profile.

In the code: DesktopSettingsDefaultsVersion, DefaultsBeforeVersion1, keepingOlderDefaults, DesktopSettingsDefaultsTest, SettingsFieldInventoryTest (every new settings field must be classified there).

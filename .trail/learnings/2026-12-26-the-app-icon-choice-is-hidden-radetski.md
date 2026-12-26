---
title: "The app icon choice is hidden for now, and every Android launcher entry shows the one winter icon"
author: Radetski
date: 2026-12-26
branch: fix/audit-2026-12-23
cost: { minutes: 6, tokens: 162326 }
id: l-3e5321cc
scope: repo
status: active
src: agent
touches:
  - app/src/main/AndroidManifest.xml
  - design/skipi_logo_default.svg
  - design/skipi_logo_long.svg
---

## Decided
- The user asked to hide the icon choice "for now" and use the New Year logo everywhere, wide versions included. The picker and the old colour variants stay in the code so the choice can come back.
- All launcher entries stay in the manifest and point to the same icon; nothing switches between them any more.
- The Home header shows the full-colour logo with its tile instead of a mark tinted with the theme's colours, because white snow would vanish on a light theme.
- Status bar, quick settings and themed icons use a plain S without snow: they are single-colour.

## Tried and ruled out
- Removing the extra launcher entries: an existing install may have any one of them enabled, and removing it takes the app off the launcher.
- Still switching entries when the theme changes: it changes nothing visible and can drop the home screen shortcut.

## Watch out
- The logo archive had no wide version. The wide one was made by extending the bands and the snow of the square winter logo.
- To bring the choice back, the setting flag, the call that switches entries and the per-entry icons must all be restored together.

In the code: AppearanceSettingsCapabilities.appIcon, LauncherIconSynchronizer (not called), activity-alias entries in app/src/main/AndroidManifest.xml, ic_skipi_logo.xml, ic_about_logo.xml, ic_qs_proxy.xml, design/skipi_logo_default.svg, design/skipi_logo_long.svg.

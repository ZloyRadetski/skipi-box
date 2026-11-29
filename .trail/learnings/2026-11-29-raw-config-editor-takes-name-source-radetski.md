---
title: "Raw config editor takes name, source and lock from the text unless the form field was changed; test traps from the hardening work"
author: Radetski
date: 2026-11-29
branch: fix/audit-2026-11-28
cost: { minutes: 8, tokens: 61313 }
id: l-53e09595
scope: repo
status: active
replaces: l-0e250f4c
src: agent
touches:
  - app/src/main/AndroidManifest.xml
  - app/src/main/kotlin/app/App.kt
  - app/src/main/kotlin/app/AppStateSlices.kt
  - app/src/main/kotlin/app/MainActivity.kt
  - app/src/main/kotlin/data/AppSettingsPreferences.kt
  - app/src/main/kotlin/data/backup/AppBackupUseCase.kt
  - app/src/main/kotlin/engine/proxy/latency/AndroidProxyLatencyTester.kt
  - app/src/main/kotlin/engine/stats/ProxyTrafficStatsService.kt
  - app/src/main/kotlin/engine/vpn/AndroidMultilink.kt
  - app/src/main/kotlin/engine/vpn/SkipiVpnService.kt
---

## Decided
- In the desktop raw config editor, a setting edited in the text wins when the matching form field was left as opened; a changed form field wins over the text. The user chose this to match Android.
- A rejected draft shows its reason on the open editor, and a second Back with the same text gives it up.
- The exit used by a short-lived second instance references no other app class; its callers flush the log first.
- A test that drives the desktop tunnel session first runs the system proxy recovery, as the app does, and wraps operations in a timeout.
- A test waits for a progress callback, not for file contents, while the app is replacing that file.

## Tried and ruled out
- Form fields always winning: an untouched field silently reverted the user's text edit.
- Flushing the log inside the short-lived exit: its test packs only that class and the probe into a jar, so any new reference fails with a missing class.
- Reading the tunnel session test hang as the reconnect loop: a new session starts with proxy recovery pending and every operation waits for it forever.
- Polling a target file with reads during a download: Windows refuses to replace an open file.

## Watch out
A failed save only reaches the editor screen if the error is stored as the editor error, not just the list message.

In the code: DesktopConfigEditorSave.kt desktopConfigEditorBasics; DesktopConfigsScreen.kt saveEditor editorSaveError; DesktopClassArchive.kt exitWithoutClassArchive; DesktopTunnelSession recoverSystemProxy; AndroidResourceFileUpdateBatchOracleTest onTargetFinished.

---
title: "Traps met while hardening the app: short-lived exit stays dependency free, tunnel session tests clear proxy recovery first, no test may hold a file the app is…"
author: Radetski
date: 2026-11-29
branch: main
cost: { minutes: 27, tokens: 281994 }
id: l-0e250f4c
scope: repo
status: active
src: agent
---

## Decided
- The exit used by a short-lived second instance references no other app class. Anything it must flush (the buffered log) is flushed by its callers.
- A test that drives the desktop tunnel session first runs the system proxy recovery, as the app does, and wraps operations in a timeout.
- A test waits for a progress callback, not for file contents, while the app is replacing that file.

## Tried and ruled out
- Flushing the log inside the short-lived exit: its test packs only that class and the probe into a jar, so any new reference fails with a missing class.
- Reading the tunnel session test hang as the reconnect loop: the real cause was that a new session on Windows or macOS starts with proxy recovery pending, and every operation waits for it forever.
- Polling a target file with reads during a download: Windows refuses to replace an open file, so the test failed there only.

## Watch out
Leaving the raw config editor now saves like Save does, but two older collection screen tests still describe the earlier leave behaviour and fail.

In the code: DesktopClassArchive.kt exitWithoutClassArchive, DesktopClassArchiveTest; DesktopTunnelSession systemProxyRecoveryInProgress and recoverSystemProxy, DesktopTunnelSessionUiThreadTest; AndroidResourceFileUpdateBatchOracleTest onTargetFinished; DesktopTrafficConfigCollectionScreenIntegrationTest rawEditMenuBack*.

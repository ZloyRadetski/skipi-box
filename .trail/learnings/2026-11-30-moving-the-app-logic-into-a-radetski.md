---
title: Moving the app logic into a Go module is not worth it while the interface stays in Kotlin
author: Radetski
date: 2026-11-30
branch: refactor/shared-settings
cost: { minutes: 1, tokens: 0 }
id: l-9352d32e
scope: repo
status: active
src: agent
touches:
  - shared/app/src/commonMain/kotlin/app/skipi/app/model/PersistedModels.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/core/DesktopCoreNative.kt
---

## Decided
The logic stays in Kotlin shared modules, and the thin-interface goal is reached by moving platform logic into the shared app layer. SKIPI Core stays the Go networking part.

## Tried and ruled out
- A Go module holding all app logic with a UI that only forwards requests: the Compose UI and the Android VPN service stay Kotlin, so the JVM and its memory remain, while the logic, its tests and a state bridge would have to be rewritten.

## Watch out
Revisit if the interface leaves the JVM or a headless daemon or command line client is needed.

In the code: `shared/app/src/commonMain/kotlin/app/skipi/app/model/PersistedModels.kt`, `PersistedSettings`, `DesktopCoreNative` in `desktopApp/src/main/kotlin/app/skipi/desktop/core/DesktopCoreNative.kt`.

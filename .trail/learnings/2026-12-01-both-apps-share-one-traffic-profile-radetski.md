---
title: "Both apps share one traffic profile repository with the Android rules, although neither app writes through it yet"
author: Radetski
date: 2026-12-01
branch: refactor/shared-settings
cost: { minutes: 15, tokens: 100515 }
id: l-9f3f7b46
scope: repo
status: active
replaces: l-b529bf32
src: agent
touches:
  - app/src/main/kotlin/data/repository/AndroidAppRepositories.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/config/DesktopRoutingRepository.kt
  - shared/app/src/commonMain/kotlin/app/skipi/app/repository/AppStateRoutingRepository.kt
  - shared/app/src/commonMain/kotlin/app/skipi/app/repository/CatalogRoutingRepository.kt
  - shared/app/src/commonTest/kotlin/app/skipi/app/repository/AppStateRoutingRepositoryTest.kt
  - shared/app/src/commonTest/kotlin/app/skipi/app/repository/CatalogRoutingRepositoryTest.kt
  - shared/app/src/commonTest/kotlin/app/skipi/app/repository/CatalogTrafficConfigRepositoryTest.kt
  - shared/app/src/commonTest/kotlin/app/skipi/app/repository/AppStateTrafficConfigRepositoryTest.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/settings/DesktopApplicationRepositoriesTest.kt
  - shared/app/src/commonMain/kotlin/app/skipi/app/repository/CatalogTrafficConfigRepository.kt
---

## Decided
The user chose to merge the traffic profile repositories now, with Android's behaviour: an edited profile keeps its place, its settings are read again from a changed document, a new one gets the Android defaults, blank text is accepted and the selection does not change. Desktop changed to match and now updates proxy groups after these writes.

## Tried and ruled out
- Waiting until the editors use shared operations: recommended because neither app calls these write methods yet, but the user wanted it done now.
- Converting every Desktop profile through the shared state on each write: it would rewrite untouched documents, so unchanged profiles are written back as stored.

## Watch out
Production edits still bypass the repository on both apps, so this changes no visible behaviour until the editors move onto it.

In the code: CatalogTrafficConfigRepository, appStateTrafficConfigRepository, DesktopTrafficConfigRepository.transformLatest, DesktopApplicationRepositoriesTest.

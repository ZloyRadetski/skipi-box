---
title: Both apps share one subscription repository through a small storage interface instead of Desktop imitating the Android app state
author: Radetski
date: 2026-11-30
branch: refactor/shared-settings
cost: { minutes: 6, tokens: 79047 }
id: l-4a795923
scope: repo
status: active
src: agent
touches:
  - shared/app/src/commonTest/kotlin/app/skipi/app/repository/CatalogSubscriptionRepositoryTest.kt
  - shared/app/src/commonTest/kotlin/app/skipi/app/repository/AppStateSubscriptionRepositoryTest.kt
---

## Decided
Repositories are merged one at a time: a shared class holds the catalogue rules, each host supplies storage and the operations that really differ, such as removal. A refresh that cannot be stored is now a failed result on both hosts.

## Tried and ruled out
- Making Desktop project its JSON libraries into the Android app state and reuse the Android repositories: a much larger change with a lossless two-way mapping needed first.
- Sharing removal: Android removes the row and its servers in one state change, Desktop removes servers through their own repository first.

## Watch out
Each step moves rules more than it shrinks code. Desktop server storage keeps records it cannot decode, and a shared server repository must not drop them.

In the code: `CatalogSubscriptionRepository`, `SubscriptionCatalogStorage`, `appStateSubscriptionRepository`, `DesktopSubscriptionRepository`.

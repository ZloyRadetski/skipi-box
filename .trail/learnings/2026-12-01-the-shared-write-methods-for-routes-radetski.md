---
title: "The shared write methods for routes and traffic profiles are used by neither app, so merging those repositories moves little code"
author: Radetski
date: 2026-12-01
branch: refactor/shared-settings
cost: { minutes: 25, tokens: 289562 }
id: l-b529bf32
scope: repo
status: active
src: agent
touches:
  - app/src/main/kotlin/data/repository/AndroidAppRepositories.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/settings/DesktopApplicationRepositories.kt
  - shared/app/src/commonMain/kotlin/app/skipi/app/repository/AppStateSubscriptionRepository.kt
  - shared/app/src/commonMain/kotlin/app/skipi/app/repository/CatalogSubscriptionRepository.kt
  - shared/app/src/commonTest/kotlin/app/skipi/app/repository/AppStateSubscriptionRepositoryTest.kt
  - shared/app/src/commonTest/kotlin/app/skipi/app/repository/CatalogSubscriptionRepositoryTest.kt
  - desktopApp/src/main/kotlin/app/skipi/desktop/config/DesktopConfigsScreen.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/config/DesktopTrafficConfigPerAppScreenIntegrationTest.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/config/DesktopTrafficConfigProfileFormsScreenIntegrationTest.kt
  - shared/ui/src/commonMain/kotlin/app/skipi/ui/config/SkipiTrafficConfigDnsTunnelEditors.kt
---

## Decided
The routing repository was merged anyway: both apps write the same fields, and the shared class now owns the rule ID counter. The traffic profile repository was left as two classes until the behaviour differences are decided.

## Tried and ruled out
- Merging the profile repositories as a pure refactor: Android keeps a profile's position, rereads its settings from the document and updates proxy groups; Desktop moves an edited profile to the end, rejects blank content and selects it when nothing is selected. One class would change behaviour on one of them.

## Watch out
Production edits bypass these methods. Android edits routes and profiles directly in the app state, Desktop edits profiles through library transforms. Real sharing needs the editors moved onto shared operations first.

In the code: RoutingRepository.update, TrafficConfigRepository.upsert and remove (reached only through SharedApplicationStore actions, which no host dispatches for these), appStateRoutingRepository, CatalogRoutingRepository, AndroidTrafficConfigRepository, DesktopTrafficConfigRepository.transformLatest.

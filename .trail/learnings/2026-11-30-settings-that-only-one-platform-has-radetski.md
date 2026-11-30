---
title: Settings that only one platform has stay out of the shared settings model
author: Radetski
date: 2026-11-30
branch: refactor/shared-settings
cost: { minutes: 10, tokens: 55545 }
id: l-54473550
scope: repo
status: active
src: agent
touches:
  - desktopApp/src/main/kotlin/app/skipi/desktop/settings/DesktopApplicationRepositories.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/settings/DesktopMultilinkRepositoryTest.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/settings/DesktopUpdateAndControlRepositoryTest.kt
  - shared/app/src/commonMain/kotlin/app/skipi/app/model/PersistedModels.kt
  - shared/app/src/commonMain/kotlin/data/repository/AppStateRecordMappers.kt
  - shared/app/src/commonTest/kotlin/data/MultilinkPersistenceTest.kt
  - shared/app/src/commonTest/kotlin/data/UpdateAndControlPersistenceTest.kt
  - shared/ui/src/commonTest/kotlin/app/skipi/ui/settings/GeneralStateMappingTest.kt
  - shared/ui/src/commonTest/kotlin/app/skipi/ui/settings/SubscriptionStateMappingTest.kt
---

## Decided
Only settings both Android and Desktop have go into the shared persisted settings. Settings one platform alone keeps (tunnel service, notifications, window, autostart, device id) stay in that platform's own model; shared screen mappers receive them as host settings. The user decided this when asked whether to add them as per-platform sections.

## Tried and ruled out
- Per-platform sections inside the shared model, proposed so the old state classes could be dropped sooner: the user said no.

## Watch out
Choices only one platform has inside a shared section are nullable, and a null keeps the stored value.

In the code: PersistedSettings, AppUpdatePreferences, GeneralHostSettings, AppearanceHostSettings.

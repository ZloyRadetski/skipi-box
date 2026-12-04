---
title: "Winter decoration was optimised without changing its look, and open screens re-read the date and power saving"
author: Radetski
date: 2026-12-01
branch: refactor/shared-settings
cost: { minutes: 18, tokens: 149799 }
id: l-2f933bd8
scope: repo
status: active
src: agent
touches:
  - shared/ui/src/desktopTest/kotlin/app/skipi/ui/background/NewYearOverlayClockTest.kt
  - shared/ui/src/desktopTest/kotlin/app/skipi/ui/background/SeasonalEventRefreshTest.kt
  - app/src/test/kotlin/ui/background/PowerSaveModeListenerTest.kt
  - shared/ui/src/commonMain/kotlin/app/skipi/ui/background/SeasonalEventState.kt
  - shared/ui/src/commonMain/kotlin/app/skipi/ui/background/NewYearScene.kt
  - shared/ui/src/commonMain/kotlin/app/skipi/ui/background/SkipiAppBackground.kt
---

## Decided
- Decorative animations, the New Year overlay included, run on the shared decorative clock, so they follow a paused frame clock.
- The season is re-read periodically while a screen stays open; Android listens for power saving switching.
- The look was kept: optimisation was limited to per-frame work, because the redraw rate is the main cost and changing it changes how the snow moves.

## Tried and ruled out
- Moving the static garland wire into its own layer: a cached layer still rasterises the paths every frame, so no real gain for the added z-order change.

## Watch out
- Decoration sizes are derived from canvas pixels, not screen density, so it looks small on dense phone screens. Left for the owner to decide.

In the code: NewYearScene.kt, SeasonalEventState.kt rememberSeasonalEvent, AppBackground.kt listenForPowerSaveMode.

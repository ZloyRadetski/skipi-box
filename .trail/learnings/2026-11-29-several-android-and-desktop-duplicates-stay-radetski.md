---
title: Several Android and Desktop duplicates stay separate because the two hosts behave differently
author: Radetski
date: 2026-11-29
branch: fix/audit-2026-11-28
cost: { minutes: 9, tokens: 32636 }
id: l-0909c18d
scope: repo
status: active
src: agent
touches:
  - app/src/main/kotlin/data/AppSettingsPreferences.kt
  - app/src/main/kotlin/engine/proxy/latency/AndroidProxyLatencyTester.kt
  - app/src/main/kotlin/engine/xray/XrayGeoRuleSanitizer.kt
  - app/src/main/kotlin/engine/xray/XrayOutboundPlanner.kt
  - app/src/main/kotlin/features/proxy/server/editor/StrategyGroupMemberSelectorPage.kt
  - app/src/main/kotlin/features/proxy/server/list/ProxyHomeAndroidInput.kt
  - app/src/main/kotlin/features/proxy/server/list/SelectGroupMemberDialog.kt
  - app/src/main/kotlin/features/resources/runtime/AndroidResourceFileDownloader.kt
  - app/src/main/kotlin/features/updater/GitHubReleaseChecker.kt
  - app/src/test/kotlin/features/config/TrafficConfigProxyGroupListAndroidOracleTest.kt
---

## Decided
Only duplicates that behave the same on both hosts were merged. Where they differ, merging waits for a product decision or for a change that can be compiled and checked on screen.

## Tried and ruled out
- One mapping for restoring backups: the fetch timeout has three different allowed ranges (desktop restore, desktop settings, fetch policy), Android restores raw values, and a blank User-Agent on desktop means "use the fallback", so normalising it changes meaning.
- One subscription update coordinator: Android locks per group, desktop serialises everything.
- One session and latency probe config builder, one set of screen hosts, one pull-to-refresh controller, one import planner: the logic, gesture state machines, curves and message texts differ widely.

## Watch out
Sorting servers by latency puts a running test before failed and untested ones. That is the long-standing order.

In the code: DesktopBackup restore and AppBackupMapper; SubscriptionUpdateUseCase and the desktop subscription fetcher; AppPullToRefresh and SkipiPullToRefresh; sortedForProxyServerList.

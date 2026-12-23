---
title: "Saved servers are never deleted because they cannot be read, and an empty list while loading is not an empty library"
author: Radetski
date: 2026-12-23
branch: main
cost: { minutes: 114, tokens: 714414 }
id: l-f0372bee
scope: repo
status: active
src: agent
---

## Decided
- A database that cannot be opened is moved aside instead of deleted, and rows that cannot be decoded are kept: a failed read once meant the loss of every server.
- Desktop shows its first frame before the servers are decoded. The visible list is empty until then, but every write starts from the raw library, so nothing can be saved from the empty list.
- The Wi-Fi name comes from what the system already delivered. While two Wi-Fi networks overlap no name is given, because the name could belong to the network being left.
- The time limit of a server ping starts when it gets a slot; counting the queue made good servers look dead in a mass ping.
- The connection duration in the Android notification is the system timer, so the notification is not redrawn each second only for the clock.

## Tried and ruled out
- Freeing more when the app is hidden: the reported fault in the memory trimming was not there, so it was left alone.
- Moving more work out of the Android application start: nothing was clearly safe to move from reading alone; it needs a trace first.

## Watch out
- The gain in memory, start time and battery is not measured yet on a phone with the VPN running for hours.
- Desktop still reads and parses the server file and builds the proxy groups on the UI thread.

In the code: `AndroidAppStateStore.kt` (`skipi.db.unreadable-<millis>`), `DesktopServerLoading.kt`, `PhysicalNetworkAvailabilityTracker.kt`, `AndroidProxyLatencyTester.kt`, `ProxyTrafficStatsService.kt`.

---
title: "Desktop follows Android for network-activated profiles and Local VPN DNS, and switches that nothing applies were removed"
author: Radetski
date: 2026-11-30
branch: refactor/shared-settings
cost: { minutes: 14, tokens: 128541 }
id: l-02754e91
scope: repo
status: active
replaces: l-231ae8e8
src: agent
touches:
  - shared/core/src/commonTest/kotlin/features/config/NetworkActivatedProfileTest.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/network/DesktopNetworkProfileActivationTest.kt
  - shared/core/src/commonMain/kotlin/features/config/NetworkActivatedProfile.kt
---

## Decided
The user accepted these: the two profile DNS switches nothing applies are removed from the editor while the file format keeps their values; Desktop hides the per-app editor; Desktop selects a network-activated profile before a connect and in network automation; the active profile's Local VPN DNS beats the Desktop switch, which is locked while a profile is active.

## Tried and ruled out
- Wiring the removed switches: one gate was removed on purpose, the other value was never read.
- Deleting the Desktop per-app screen: its render tests are the Desktop coverage of a shared screen Android uses, so it is only hidden behind a flag.

## Watch out
With Ethernet and Wi-Fi both connected, Wi-Fi decides the profile, matching the network rules. The connect-time wiring has no unit test and nothing here was tried on a live connection. Desktop FakeDNS works only when Core answers the TUN DNS.

In the code: networkActivatedProfileId, withNetworkActivatedProfile, activateNetworkProfile, desktopLocalDnsSwitch, showPerAppEditor.

---
title: "The kill switch toggle is gone: Android's own setting blocks leaks, and a lost tunnel always blocks traffic"
author: VQSeGo
date: 2027-01-01
branch: main
id: l-074b5ae7
scope: repo
status: active
src: agent
---

## Decided
The user chose one "leak blocking" row instead of a toggle and a separate "system VPN settings" row. Both opened the same Android page, and only Android can block connections without a VPN. The row reports what Android says and opens that page.

The toggle's only effect of its own was what happens when the tunnel cannot be restored after a network change. The user chose to always block traffic and keep retrying, knowing there is no internet until the tunnel is back or the VPN is switched off by hand.

On the welcome screen a permission reads "allowed" only when the system confirms it.

## Tried and ruled out
- Marking background work as allowed once its settings were opened: it showed "allowed" after a refusal too.

## Watch out
- Android tells whether it blocks leaks only to a running VPN service and only since Android 10; otherwise the row shows how to switch it on.
- A phone maker's own "work in background" setting is not the battery optimisation exemption Android reports, so a user may have allowed one and still be asked for the other.
- Nothing here was tried on a phone yet.
- One Desktop test about removing an unreadable server from chains already failed on a clean 0.5.4. It expects the missing hop to be dropped, while chains deliberately keep it since December 23.

In the code: SkipiVpnService.systemLeakBlocking and reloadRuntimeAfterNetworkHandover; SkipiVpnSettingsScreen leakBlocking; retired backup key enableKillSwitch; DesktopSubscriptionRefreshCommitAdapterTest targetOpaqueRowIsRemovedAndItsCompositeReferencesArePruned.

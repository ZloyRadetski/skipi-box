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
The user asked for errors to be visible on Desktop. Home's status banner was removed on purpose in October, so it was not brought back: Desktop got a counterpart of Android's toast, and only failures, refused requests and a tunnel that stopped by itself are shown.

Under TUN a ping looks a server's name up in the running session's DNS. The names of all servers in the list therefore go to the direct DNS, not only the connected one's: the proxy DNS gives the address meant for the tunnel's exit.

The log uses Home's pull gesture; its own copy let two animations finish one refresh, which is what made the text jump.

## Tried and ruled out
- Marking background work as allowed once its settings were opened: it showed "allowed" after a refusal too.

## Watch out
- Android tells whether it blocks leaks only to a running VPN service and only since Android 10; otherwise the row shows how to switch it on.
- A phone maker's own "work in background" setting is not the battery optimisation exemption Android reports, so a user may have allowed one and still be asked for the other.
- Nothing here was tried on a phone yet.
- One Desktop test about removing an unreadable server from chains already failed on a clean 0.5.4. It expects the missing hop to be dropped, while chains deliberately keep it since December 23.

In the code: SkipiVpnService.systemLeakBlocking and reloadRuntimeAfterNetworkHandover; SkipiVpnSettingsScreen leakBlocking; retired backup key enableKillSwitch; DesktopSubscriptionRefreshCommitAdapterTest targetOpaqueRowIsRemovedAndItsCompositeReferencesArePruned.
- The ping fix is mostly in Core: it works in full only after a Core release and a version bump here.
- The user chose to leave the Desktop test about pruning an unreadable server from chains failing for now.
- None of this was tried in a running app yet.

In the code: DesktopNotices, desktopMessageNeedsAttention, DesktopPaste, SkipiPullToRefreshController, startupProxyServerDomains in DesktopSelectedServerXrayConfigFactory; skipi-core MeasureTcpDelay and resolveServersBySession; targetOpaqueRowIsRemovedAndItsCompositeReferencesArePruned.

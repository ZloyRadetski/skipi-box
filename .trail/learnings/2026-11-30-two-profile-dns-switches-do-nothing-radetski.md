---
title: "Two profile DNS switches do nothing on either platform, and Desktop does not apply per-app or network activation"
author: Radetski
date: 2026-11-30
branch: refactor/shared-settings
cost: { minutes: 12, tokens: 138393 }
id: l-231ae8e8
scope: repo
status: active
src: agent
touches:
  - shared/core/src/commonTest/kotlin/features/config/TrafficProfileEveryValueTest.kt
  - desktopApp/src/test/kotlin/app/skipi/desktop/tunnel/DesktopProfileEveryValueTest.kt
---

## Decided
Desktop applies the profile's FakeDNS when Core answers the TUN's queries, as Android does with its local DNS. The other gaps were reported to the user and left for a decision.

## Tried and ruled out
- Wiring the "direct DNS for proxy servers" switch back: an earlier commit removed the gate on purpose so proxy server names always resolve through direct DNS.
- Wiring "resolve proxy server domains": no version of the code ever read it, so any behaviour would be invented.

## Watch out
Both switches are still shown in the profile editor. Desktop also shows per-app and network activation editors whose values no tunnel code reads. FakeDNS on Windows was not tried on a live connection; the system DNS cache may keep fake addresses after disconnect.

In the code: enableResolveProxyServerDomain, enableDirectDnsForProxyServerDomains (removed gate: f84172bc), proxyAppListMode, TrafficConfigNetworkActivation, planDesktopXrayDns, TrafficProfileEveryValueTest, DesktopProfileEveryValueTest.

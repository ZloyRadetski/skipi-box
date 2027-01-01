---
title: Least load does not stop a balancer from switching servers; it switches more often than lowest ping
author: VQSeGo
date: 2027-01-01
branch: main
id: l-db760501
scope: repo
status: active
src: agent
touches:
  - desktopApp/build.gradle.kts
---

## Decided
- A balancer that jumps between servers is left on lowest ping, because least load picks the server whose delay varied least in the last checks. Between healthy servers that difference is mostly chance, so the winner changes more often, and the chosen server is slower.
- Keeping the current server until another is clearly faster was offered as a change to the Core; the user declined it.
- Moving to a new Core takes three values, not two: the Core version, the Xray version and the checksum of the Desktop geo archive, because that archive comes from the Xray release. The checksum was forgotten once and clean Desktop builds failed.
- A server a cancelled ping did not reach keeps its earlier result or stays empty, because "Error" beside it reads as a broken server. An old test demanded the error; it came with a code move and no reason was recorded, so its expectation was changed at the user's request.
- Desktop takes the balancer's current server from the connection log, not from traffic counters as Android does, because Desktop runs Core without those counters and already reads that log.
- The welcome screen has its own list of accent colours, because the stored colour index right after Android's list means "own colour": a longer list there would change what people have saved.

## Tried and ruled out
- Averaging lowest ping over more checks: a server counts as alive until every check in the window has failed, so a dead one would stay in use for minutes.
- Expecting one server while baselines are set: the expected count is only a minimum, every server under the baseline shares the connections.
- Blaming the errors on the network change when the VPN is switched during a ping: the Desktop logs had no such wave of failures.

## Watch out
- The comparison is a simulation with made-up delays plus reading Xray's code, not a measurement on real servers.
- A second Desktop build uses the data folder, the single instance channel and the skipi:// registration of the installed one. To try it side by side on Linux, start it with its own APPDATA, XDG_RUNTIME_DIR, XDG_CONFIG_HOME and XDG_DATA_HOME, and keep the real session bus address. This way of starting was written from the code and not tried yet.

In the code: XRAY_CORE_VERSION and SKIPI_CORE_VERSION in BuildConfig.kt, expectedGeoArchiveSha256 in desktopApp/build.gradle.kts (Xray-windows-64.zip), DesktopInstanceChannel.defaultPath; Xray app/router/strategy_leastload.go.
- With the connection log switched off Desktop does not name the server.

In the code: ProxyHomeLatencyRunner, RecentMember, DesktopConnectionLog.activeMember, OnboardingAccentColors, keyColorFor in ui/Theme.kt.

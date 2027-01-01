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
The user wants the subscription's least load balancers on SKIPI's own engine, two servers at once included, because lowest ping keeps switching servers. The settings are Xray's own and optional; a group without them keeps its old meaning, because what a strategy means is the user's call.

Probes of such a balancer rest without traffic, because probing servers nobody uses only costs battery.
SKIPI no longer tells Android which network the tunnel runs over, because it did so 0.75 s late: after Wi-Fi was switched off the VPN had no live network just as Android told the apps about the change, and Telegram showed "Waiting for network" for about a minute. The user confirmed on a phone with Android 17 that it is gone.
- "Proxy" for a raw server means the balancer its JSON sends everything else to, because the first outbound alone loses the other servers and the reserve. Ordinary raw servers with a reserve inside had the same fault as subscription balancers.
- The provider only adds names of the members. Strategy and checks stay in Xray's own fields, because then older SKIPI versions, the JSON editor and SKIPI read the same settings.
- Under SKIPI's own rules a balancer never falls back to direct, because the rule said proxy. The JSON's own rules keep the way out their author chose, except in the strict full tunnel.
- This replaces the earlier decision of the same day to keep subscription balancers as raw JSON servers, because the user meant proxy groups shown among the servers of the subscription.
- The group belongs to the subscription: a refresh overwrites the user's edits, because the user chose that over locking the editor.
- Members are found by name in the same subscription. If one is missing, the balancer stays a raw server, because a group without it would quietly differ from what the provider set up.
- The raw server fix stays needed: ordinary servers with a reserve inside are still raw JSON.
The rules of the balancer's JSON are stored in the group and apply while SKIPI has none of its own, because ordinary servers of the same subscription already work that way and different balancers need different rules. The earlier warning that such groups must ship together with a config is no longer true.

## Tried and ruled out
- Marking background work as allowed once its settings were opened: it showed "allowed" after a refusal too.
- Letting probes rest without touching the age of the results: it fails because results expire, every server then counts as dead and the first connection after a pause goes to the fallback.
- Turning such a server into a SKIPI group: whoever has no rules in SKIPI would lose the rules written in the JSON, and the members would need hidden servers in the list.
- The earlier objection that members would need hidden servers in the list was wrong where the provider lists every member as a server too.
- One config with common rules for everybody: Wi-Fi and LTE servers treat torrents and local sites differently, and one config cannot do both.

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
- With baselines set, "expected" is a minimum, so every server under the limit gets connections. Exactly two servers means no baselines.
- Xray runs one prober per config, so one such group switches every balancer of the config to the burst prober.
- A raw server whose rules name such a group still uses the plain prober, because its config may bring its own.
- Not measured on a device. The resting part needs the next Core release.

In the code: LeastLoadSettings, XrayOutboundPlan.observatoryEntry, burstSampling; skipi-core patches/xray-observatory, app/observatory/burst.
- It showed only from Wi-Fi to mobile, because mobile lingers for 30 s the other way.
- Recreating the tunnel after a change is still needed: it is about the core's old sockets, not about what Android reports.

In the code: SkipiVpnService.establishTun, setUnderlyingNetworks; logcat ConnectivityService "changed underlying networks".
- Until the first checks finish, a second or two after start, connections use the first member. If that one is dead, they fail.
- The ping of such a server measures its first outbound, not the best member.
- Checked with a real core on one machine: a dead first server, then a second one stopped while running.

In the code: CustomXrayOwnBalancer.kt, CustomXrayDnsRewriter.kt, CustomXrayStrictTunnel.kt, customXrayConfigMemberNames.
- A group follows SKIPI's rules, not the rules written in the JSON. Whoever has no rules in SKIPI loses, for example, direct access to local sites, so this should ship together with a config that brings them.
- CoreLogStorageTest.persistedAppRepositoryRoundTrips fails now and then under full load: it reads the file without waiting for the background write.

In the code: ProvidedBalancer.kt, SubscriptionServerCollectionReconciler.kt, StrategyGroup.sourceBalancerTag.
- An edited group keeps these rules; there is no screen that shows them.
- On Desktop a raw server loses the rules of its JSON when the active profile is empty, on Android it keeps them. Groups keep them on both.

In the code: GroupRouting.kt (providedRouting, toGroupRouting), StrategyGroup.sourceRouting.

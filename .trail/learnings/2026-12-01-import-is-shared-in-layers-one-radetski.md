---
title: "Import is shared in layers: one parser chain for both apps first, what gets added after parsing still differs"
author: Radetski
date: 2026-12-01
branch: refactor/shared-settings
cost: { minutes: 1, tokens: 1966 }
id: l-039319ff
scope: repo
status: active
src: agent
---

## Decided
Import is being shared in layers. The parser chain (custom JSON, Mihomo YAML with providers, WireGuard, links) is now one shared class for both JVM hosts; each host only listens to what was left out, because logging or showing it was the only way the two copies differed.

## Tried and ruled out
- Merging what happens after parsing in the same step: because Desktop home import also adds plain subscription URLs and traffic profiles and accepts http install links, while Android installs one https subscription link or adds servers only. That needs a product decision.

## Watch out
The shared application module now depends on the YAML module in its JVM source set, because the chain loads YAML itself.

In the code: JvmProxyServerImportPipeline, ProxyServerImportListener, AndroidProxyServerImportLogger, DesktopMihomoPayloadImporter, DesktopProxyImportPlanner, SubscriptionInstallUriParsingPolicy.

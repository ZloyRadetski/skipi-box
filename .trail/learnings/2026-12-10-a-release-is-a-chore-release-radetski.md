---
title: "A release is a chore(release) commit that bumps the version in buildSrc, then an annotated vX.Y.Z tag"
author: Radetski
date: 2026-12-10
branch: main
cost: { minutes: 1, tokens: 925 }
id: l-2cb71cbc
scope: repo
status: active
src: agent
touches:
  - buildSrc/src/main/kotlin/BuildConfig.kt
---

## Decided
Releasing the app and its shared core means a `chore(release): version X.Y.Z` commit that changes only `VERSION_NAME` in `buildSrc/src/main/kotlin/BuildConfig.kt`, followed by an annotated tag `vX.Y.Z` on that commit. Push the branch and the tag together.

## Tried and ruled out
Nothing else was tried. The patch step was picked to match the 0.5.1 and 0.5.2 releases; a minor bump would be a separate decision.

## Watch out
In the code: `buildSrc/src/main/kotlin/BuildConfig.kt` (`ProjectConfig.VERSION_NAME`), tags `v0.5.2`, `v0.5.3`.
Commits must not carry AI attribution lines, per `.claude/git-policy.yaml`.
The SKIPI Core native version (`SKIPI_CORE_VERSION`, now v1.5.2) is a separate constant and was not changed by this release.

---
title: "Subscription groups are dragged anywhere among the servers, and their place and open state are kept with the subscription"
author: Radetski
date: 2026-12-07
branch: main
cost: { minutes: 1, tokens: 1694 }
id: l-7ee898d5
scope: repo
status: active
src: agent
touches:
  - shared/app/src/commonMain/kotlin/app/skipi/app/home/ProxyHomeStore.kt
  - shared/ui/src/commonMain/kotlin/app/skipi/ui/home/ProxyHomePageGrid.kt
---

## Decided
The user chose: a collapsible group (section) in a subscription can be dragged by a grip on its header to any place in the list, including above or between the servers that are in no group, and not only among other groups. The place is kept for the user's own groups and for the provider's. Whether a group is open or closed is kept too, so it survives a restart and a refresh.

A group's place is stored as how many servers in no group are above it. When it is dropped after all of them, nothing is stored, so servers the provider adds later show above it. The count is used rather than "after server X" because a server named that way can vanish, be renamed or be moved into a group by a refresh, and then the group would have nothing to stand after. With a count it stays where it is shown when the list is sorted by latency.

While a group is dragged, every group shows closed, so only headers and servers in no group change places. Dragging is off while searching or selecting servers, because then not every server in no group is shown and the count would be wrong.

Open/closed is saved when the header is tapped. The store sends every group opened or closed this session with each save, so a quick second tap is not lost before the host sends the first save back. These saves skip the store's busy gate. "Reset" in the group menu keeps which groups are open, and open/closed alone does not make "Reset" appear.

In the code: `SubscriptionSectionEdits.serversAbove` and `SubscriptionSectionEdits.expanded`, `withSectionsArranged`, `withSectionExpanded` and `isSectionExpanded`. `withSectionMoved` (menu Up/Down) swaps places too. `ProxyHomePresentation.expandedSectionIds` replaced `toggledSectionIds`, which held toggles against the default. `sectionDragKeys`, `sectionDragRows`, `sectionArrangement` and `arrangedSections` are in SectionListRows.kt. The grip is `draggableHandle` (no long press), because a long press on the header opens its menu.

## Tried and ruled out
- Drag only among groups, with servers in no group always first: the user wanted groups above or between those servers too.
- Menu items only ("Above the servers"/"Below the servers"): the user wanted dragging.
- Keeping open/closed as session toggles against the default: they flip when the provider changes the default, and they don't survive a restart.

## Watch out
- A dropped arrangement shows until the saved edits come back, but only while `page.serverSections` is the same object. A change in between, such as a latency update, can show the old order for a moment.
- Nothing was built or run: Gradle in skipi-box needs the user's go-ahead.

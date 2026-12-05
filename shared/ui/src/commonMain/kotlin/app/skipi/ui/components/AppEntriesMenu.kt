// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.components

import androidx.compose.runtime.Composable

/** A [SkipiMenu] of one list of commands. It opens next to the layout it is composed in, and choosing closes it. */
@Composable
fun AppEntriesMenu(
    show: Boolean,
    items: List<SkipiMenuItem>,
    onDismissRequest: () -> Unit = {},
) {
    val sections = listOf(SkipiMenuSection(items))
    SkipiMenu(
        expanded = show && items.isNotEmpty(),
        onDismissRequest = onDismissRequest,
        sections = sections,
        closeOnSelection = true,
    )
}

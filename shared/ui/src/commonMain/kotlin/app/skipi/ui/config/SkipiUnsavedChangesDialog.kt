// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.config

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.skipi.ui.components.AppWindowDialog
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_save
import app.skipi.ui.resources.unsaved_changes_discard
import app.skipi.ui.resources.unsaved_changes_title
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton

/** Asked when an editor is left with edits. A tap outside keeps editing. */
@Composable
fun SkipiUnsavedChangesDialog(
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    AppWindowDialog(
        show = true,
        title = stringResource(Res.string.unsaved_changes_title),
        onDismissRequest = onDismissRequest,
    ) {
        // Stacked: the translated labels do not fit two half-width buttons on a phone.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                text = stringResource(Res.string.common_save),
                onClick = onSave,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(Res.string.unsaved_changes_discard),
                onClick = onDiscard,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * The Back action of an editor: leaves at once through [onDiscard] when nothing changed, and otherwise asks first.
 * The dialog is part of this call, so it needs no placing by the caller.
 */
@Composable
fun unsavedChangesBack(
    hasChanges: () -> Boolean,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
): () -> Unit {
    var asking by remember { mutableStateOf(false) }
    if (asking) {
        SkipiUnsavedChangesDialog(
            onSave = {
                asking = false
                onSave()
            },
            onDiscard = {
                asking = false
                onDiscard()
            },
            onDismissRequest = { asking = false },
        )
    }
    return { if (hasChanges()) asking = true else onDiscard() }
}

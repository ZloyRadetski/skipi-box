// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import app.skipi.ui.resources.configs_name
import app.skipi.ui.resources.desktop_config_editor_content
import app.skipi.ui.resources.desktop_config_editor_diagnostics
import app.skipi.ui.resources.desktop_config_editor_edit_title
import app.skipi.ui.resources.desktop_config_editor_groups
import app.skipi.ui.resources.desktop_config_editor_invalid
import app.skipi.ui.resources.desktop_config_editor_lock_updates
import app.skipi.ui.resources.desktop_config_editor_lock_updates_summary
import app.skipi.ui.resources.desktop_config_editor_new_title
import app.skipi.ui.resources.desktop_config_editor_parsed
import app.skipi.ui.resources.desktop_config_editor_rules
import app.skipi.ui.resources.desktop_config_editor_source_url
import app.skipi.ui.resources.desktop_config_editor_subtitle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import features.config.analyzeShadowrocketConfig
import app.skipi.ui.config.SkipiTrafficConfigRawEditor
import app.skipi.ui.config.SkipiTrafficConfigRawEditorLabels
import app.skipi.ui.config.SkipiTrafficConfigRawEditorState
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_save
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun DesktopEditorStatusContent(message: String) {
    Text(message, color = ConfigMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp))
}

@Composable
internal fun DesktopConfigEditor(
    draft: DesktopConfigDraft,
    contentPadding: PaddingValues,
    statusMessage: String? = null,
    onBack: (name: String, content: String, sourceUrl: String, updateLocked: Boolean) -> Unit,
    onSave: (name: String, content: String, sourceUrl: String, updateLocked: Boolean) -> Boolean,
) {
    var name by remember(draft.id) { mutableStateOf(draft.name) }
    var sourceUrl by remember(draft.id) { mutableStateOf(draft.sourceUrl) }
    var updateLocked by remember(draft.id) { mutableStateOf(draft.updateLocked) }
    var content by remember(draft.id) { mutableStateOf(draft.content) }
    // The counts and diagnostics follow the text a moment after typing stops, parsed off the UI thread: a parse per
    // keystroke lagged on a long config and pushed the saved profiles out of the analysis cache.
    var analysis by remember(draft.id) { mutableStateOf(draft.content.analyzeShadowrocketConfig()) }
    LaunchedEffect(content) {
        delay(ConfigEditorAnalysisDebounceMillis)
        analysis = withContext(Dispatchers.Default) { content.analyzeShadowrocketConfig() }
    }
    SkipiTrafficConfigRawEditor(
        state = SkipiTrafficConfigRawEditorState(
            configId = draft.id,
            name = name,
            sourceUrl = sourceUrl,
            updateLocked = updateLocked,
            content = content,
            ruleCount = analysis.rules.size,
            proxyGroupCount = analysis.proxyGroups.size,
            diagnostics = analysis.diagnostics,
        ),
        labels = SkipiTrafficConfigRawEditorLabels(
            newConfigTitle = stringResource(Res.string.desktop_config_editor_new_title),
            editConfigTitle = stringResource(Res.string.desktop_config_editor_edit_title),
            subtitle = stringResource(Res.string.desktop_config_editor_subtitle),
            save = stringResource(Res.string.common_save),
            name = stringResource(Res.string.configs_name),
            sourceUrl = stringResource(Res.string.desktop_config_editor_source_url),
            lockUpdates = stringResource(Res.string.desktop_config_editor_lock_updates),
            lockUpdatesSummary = stringResource(Res.string.desktop_config_editor_lock_updates_summary),
            parsedTitle = stringResource(Res.string.desktop_config_editor_parsed),
            invalidTitle = stringResource(Res.string.desktop_config_editor_invalid),
            rules = stringResource(Res.string.desktop_config_editor_rules),
            proxyGroups = stringResource(Res.string.desktop_config_editor_groups),
            diagnostics = stringResource(Res.string.desktop_config_editor_diagnostics),
            content = stringResource(Res.string.desktop_config_editor_content),
        ),
        padding = contentPadding,
        isWideScreen = true,
        onNameChange = { name = it },
        onSourceUrlChange = { sourceUrl = it },
        onUpdateLockedChange = { updateLocked = it },
        onContentChange = { content = it },
        onBack = { onBack(name, content, sourceUrl, updateLocked) },
        onSave = { onSave(name, content, sourceUrl, updateLocked) },
        statusContent = statusMessage?.let { message ->
            { DesktopEditorStatusContent(message) }
        },
    )
}

/** How long the raw config editor waits after the last keystroke before it parses the text again. */
private const val ConfigEditorAnalysisDebounceMillis = 250L

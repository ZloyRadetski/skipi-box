// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.subscription

import app.skipi.ui.components.AppWindowDialog
import app.skipi.ui.config.unsavedChangesBack
import app.skipi.ui.components.DeleteConfirmationDialog
import app.skipi.ui.components.WarningConfirmDialog
import app.skipi.ui.resources.*
import app.skipi.ui.text.formatTemplate
import app.skipi.ui.text.themedFontWeight
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.byValue
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.then
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import features.subscription.SubscriptionDeviceHeadersMode
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownItem
import app.skipi.ui.components.SkipiIcon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.preference.SwitchPreference
import app.skipi.ui.components.SkipiSpinnerPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import features.subscription.SubscriptionExpiryReminder
import features.subscription.sanitizeSubscriptionIntervalInput

private fun normalizeSubscriptionUserAgent(value: String, defaultUserAgent: String): String {
    val trimmed = value.trim()
    return if (trimmed.isBlank() || (trimmed.startsWith("SKIPI/") && trimmed.endsWith("/Android"))) {
        defaultUserAgent
    } else {
        value
    }
}

@Composable
fun SubscriptionGroupEditorDialog(
    show: Boolean,
    group: SubscriptionGroupUiState?,
    nextGroupId: Int,
    userAgentOptions: List<String>,
    defaultUserAgent: String,
    defaultExpiryReminders: List<SubscriptionExpiryReminder>,
    confirmDeletion: Boolean,
    isManualGroup: Boolean = false,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit,
    onSave: (SubscriptionGroupUiState, isNew: Boolean) -> Unit,
    onDelete: ((SubscriptionGroupUiState) -> Unit)? = null,
    onInvalidUrl: () -> Unit,
) {
    val isEditing = group != null
    val builtIn = group?.builtIn == true
    val isManual = isManualGroup || builtIn || (group != null && group.url.isBlank())
    val newGroupName = stringResource(Res.string.subscription_new_group)
    val defaultGroupName = stringResource(Res.string.subscription_default_group)
    val unnamedGroupName = stringResource(Res.string.subscription_unnamed_group)

    var name by remember(show, group?.id, newGroupName, defaultGroupName, builtIn) {
        mutableStateOf(
            when {
                builtIn -> group.name.ifBlank { defaultGroupName }
                else -> group?.name ?: newGroupName
            },
        )
    }
    var url by remember(show, group?.id) { mutableStateOf(group?.url ?: "") }
    var ageSecretKey by remember(show, group?.id) { mutableStateOf(group?.ageSecretKey ?: "") }
    val initialUserAgent = remember(show, group?.id, group?.userAgent, defaultUserAgent) {
        normalizeSubscriptionUserAgent(group?.userAgent.orEmpty(), defaultUserAgent)
    }
    val userAgentPresets = remember(userAgentOptions, defaultUserAgent) {
        (listOf(defaultUserAgent) + userAgentOptions.map { normalizeSubscriptionUserAgent(it, defaultUserAgent) }).distinct()
    }
    val customUserAgentIndex = userAgentPresets.size
    var userAgentIndex by remember(show, group?.id, initialUserAgent, userAgentPresets) {
        mutableIntStateOf(userAgentPresets.indexOf(initialUserAgent).takeIf { it >= 0 } ?: customUserAgentIndex)
    }
    var customUserAgent by remember(show, group?.id, initialUserAgent) {
        mutableStateOf(initialUserAgent.takeIf { it !in userAgentPresets }.orEmpty())
    }
    var interval by remember(show, group?.id) {
        mutableStateOf(sanitizeSubscriptionIntervalInput(group?.updateInterval.orEmpty()))
    }
    var updateViaProxy by remember(show, group?.id) {
        mutableStateOf(group?.updateViaProxy ?: false)
    }
    var deviceHeadersChoice by remember(show, group?.id) {
        mutableStateOf(SubscriptionDeviceHeadersMode.fromSerialized(group?.deviceHeaders))
    }
    var autoOverrideRules by remember(show, group?.id) {
        mutableStateOf(group?.autoOverrideRules ?: true)
    }
    var notifyOnExpiry by remember(show, group?.id) {
        mutableStateOf(group?.notifyOnExpiry ?: true)
    }
    var followProviderSections by remember(show, group?.id) {
        mutableStateOf(group?.followProviderSections ?: true)
    }
    var useCustomReminders by remember(show, group?.id) {
        mutableStateOf(group?.customExpiryReminders != null)
    }
    var customReminders by remember(show, group?.id) {
        mutableStateOf(group?.customExpiryReminders ?: defaultExpiryReminders)
    }
    var showCustomUserAgentDialog by remember { mutableStateOf(false) }
    var showHttpSubscriptionWarning by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }
    val customUserAgentDraftState = rememberTextFieldState(initialText = customUserAgent)
    val customSummary = customUserAgent.trim().ifBlank {
        stringResource(Res.string.subscription_user_agent_custom_summary)
    }
    val userAgentItems = userAgentPresets.map { preset -> DropdownItem(text = preset, summary = preset) } +
        DropdownItem(text = stringResource(Res.string.subscription_user_agent_custom), summary = customSummary)
    val selectedUserAgentIndex = userAgentIndex.coerceIn(0, customUserAgentIndex)
    val resolvedUserAgent = userAgentPresets.getOrNull(userAgentIndex)
        ?: normalizeSubscriptionUserAgent(customUserAgent, defaultUserAgent)

    fun saveGroup(allowPlainHttp: Boolean = false) {
        val savedUrl = url.trim()
        when (validateSubscriptionGroupDraft(savedUrl, interval, allowInsecureHttp = allowPlainHttp)) {
            SubscriptionGroupDraftIssue.InvalidInterval -> return
            SubscriptionGroupDraftIssue.InvalidUrl -> {
                onInvalidUrl()
                return
            }
            SubscriptionGroupDraftIssue.InsecureHttpConfirmationRequired -> {
                showHttpSubscriptionWarning = true
                return
            }
            null -> Unit
        }

        showHttpSubscriptionWarning = false
        val savedUserAgent = userAgentPresets.getOrNull(userAgentIndex)
            ?: normalizeSubscriptionUserAgent(customUserAgent, defaultUserAgent)
        val savedGroup = group?.copy(
            name = if (group.builtIn) group.name else name.trim().ifBlank { unnamedGroupName },
            url = savedUrl,
            hwid = "",
            deviceHeaders = deviceHeadersChoice.serialized,
            ageSecretKey = ageSecretKey.trim(),
            userAgent = savedUserAgent,
            updateInterval = interval.trim().takeIf { savedUrl.isNotBlank() }.orEmpty(),
            updateViaProxy = updateViaProxy && savedUrl.isNotBlank(),
            autoOverrideRules = autoOverrideRules,
            notifyOnExpiry = notifyOnExpiry,
            customExpiryReminders = if (useCustomReminders) customReminders else null,
            followProviderSections = followProviderSections,
        ) ?: SubscriptionGroupUiState(
                id = nextGroupId,
                name = name.trim().ifBlank { unnamedGroupName },
                url = savedUrl,
                hwid = "",
                deviceHeaders = deviceHeadersChoice.serialized,
                ageSecretKey = ageSecretKey.trim(),
                userAgent = savedUserAgent,
                updateInterval = interval.trim().takeIf { savedUrl.isNotBlank() }.orEmpty(),
                updateViaProxy = updateViaProxy && savedUrl.isNotBlank(),
                autoOverrideRules = autoOverrideRules,
                enabled = true,
                notifyOnExpiry = notifyOnExpiry,
                customExpiryReminders = if (useCustomReminders) customReminders else null,
                followProviderSections = followProviderSections,
            )
        onSave(savedGroup, group == null)
        onDismissRequest()
    }

    val dialogTitle = when {
        isEditing -> if (isManual) stringResource(Res.string.subscription_edit) else stringResource(Res.string.subscription_edit)
        else -> if (isManual) stringResource(Res.string.subscription_add) else stringResource(Res.string.subscription_add)
    }

    fun hasChanges(): Boolean =
        name != (if (builtIn) group.name.ifBlank { defaultGroupName } else group?.name ?: newGroupName) ||
            url != group?.url.orEmpty() ||
            ageSecretKey != group?.ageSecretKey.orEmpty() ||
            resolvedUserAgent != initialUserAgent ||
            interval != sanitizeSubscriptionIntervalInput(group?.updateInterval.orEmpty()) ||
            updateViaProxy != (group?.updateViaProxy ?: false) ||
            deviceHeadersChoice != SubscriptionDeviceHeadersMode.fromSerialized(group?.deviceHeaders) ||
            autoOverrideRules != (group?.autoOverrideRules ?: true) ||
            notifyOnExpiry != (group?.notifyOnExpiry ?: true) ||
            followProviderSections != (group?.followProviderSections ?: true) ||
            (if (useCustomReminders) customReminders else null) != group?.customExpiryReminders

    val askingDismiss = unsavedChangesBack(
        hasChanges = ::hasChanges,
        onSave = { saveGroup() },
        onDiscard = onDismissRequest,
    )

    AppWindowDialog(
        show = show,
        title = dialogTitle,
        onDismissRequest = askingDismiss,
        onDismissFinished = onDismissFinished,
    ) {
        key(show, group?.id, builtIn) {
            var showAdvanced by remember { mutableStateOf(false) }
            val hasUrl = url.isNotBlank()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextField(
                    state = rememberTextFieldState(initialText = name),
                    inputTransformation = InputTransformation {
                        name = asCharSequence().toString()
                    },
                    label = stringResource(Res.string.subscription_group_name),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    enabled = !builtIn,
                )
                TextField(
                    state = rememberTextFieldState(initialText = url),
                    inputTransformation = InputTransformation {
                        url = asCharSequence().toString()
                    },
                    label = stringResource(subscriptionUrlLabel(url)),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                AnimatedVisibility(
                    visible = hasUrl,
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextField(
                            state = rememberTextFieldState(initialText = interval),
                            inputTransformation = InputTransformation
                                .byValue { _, proposed ->
                                    sanitizeSubscriptionIntervalInput(proposed.toString())
                                }
                                .then { interval = asCharSequence().toString() },
                            label = stringResource(Res.string.subscription_auto_update_interval),
                            lineLimits = TextFieldLineLimits.SingleLine,
                        )
                        SubscriptionOptionsCard {
                            SwitchPreference(
                                title = stringResource(Res.string.subscription_update_via_proxy),
                                summary = stringResource(Res.string.subscription_update_via_proxy_summary),
                                checked = updateViaProxy,
                                onCheckedChange = { updateViaProxy = it },
                            )
                        }
                        SubscriptionOptionsCard {
                            SwitchPreference(
                                title = stringResource(Res.string.subscription_notify_on_expiry),
                                summary = stringResource(Res.string.subscription_notify_on_expiry_summary),
                                checked = notifyOnExpiry,
                                onCheckedChange = { notifyOnExpiry = it },
                            )
                            AnimatedVisibility(
                                visible = notifyOnExpiry,
                                enter = fadeIn() + expandVertically(),
                                exit = shrinkVertically(),
                            ) {
                                Column {
                                    SwitchPreference(
                                        title = stringResource(Res.string.subscription_custom_reminders_toggle),
                                        summary = stringResource(Res.string.subscription_custom_reminders_toggle_summary),
                                        checked = useCustomReminders,
                                        onCheckedChange = { useCustomReminders = it },
                                    )
                                    if (useCustomReminders) {
                                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                            SubscriptionExpiryReminderList(
                                                reminders = customReminders,
                                                onRemindersChange = { customReminders = it },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(Res.string.subscription_advanced),
                        style = MiuixTheme.textStyles.body1.copy(fontWeight = themedFontWeight(FontWeight.Medium)),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        text = if (showAdvanced) "\u25B4" else "\u25BE",
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                AnimatedVisibility(
                    visible = showAdvanced,
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubscriptionOptionsCard {
                            SwitchPreference(
                                title = stringResource(Res.string.subscription_auto_override_rules),
                                summary = stringResource(Res.string.subscription_auto_override_rules_summary),
                                checked = autoOverrideRules,
                                onCheckedChange = { autoOverrideRules = it },
                            )
                        }
                        if (hasUrl) {
                            SubscriptionOptionsCard {
                                SwitchPreference(
                                    title = stringResource(Res.string.subscription_follow_provider_sections),
                                    summary = stringResource(Res.string.subscription_follow_provider_sections_summary),
                                    checked = followProviderSections,
                                    onCheckedChange = { followProviderSections = it },
                                )
                            }
                            TextField(
                                state = rememberTextFieldState(initialText = ageSecretKey),
                                inputTransformation = InputTransformation {
                                    ageSecretKey = asCharSequence().toString()
                                },
                                label = stringResource(Res.string.subscription_age_secret_key),
                                lineLimits = TextFieldLineLimits.SingleLine,
                            )
                            SubscriptionOptionsCard {
                                SkipiSpinnerPreference(
                                    title = stringResource(Res.string.subscription_user_agent),
                                    // The value on the right already says which preset is chosen; the string itself
                                    // is worth showing only for a custom one, where the right side just says "custom".
                                    summary = resolvedUserAgent.takeIf { selectedUserAgentIndex == customUserAgentIndex },
                                    items = userAgentItems,
                                    selectedIndex = selectedUserAgentIndex,
                                    onSelectedIndexChange = { index ->
                                        if (index == customUserAgentIndex) {
                                            customUserAgentDraftState.setTextAndPlaceCursorAtEnd(
                                                customUserAgent.ifBlank { resolvedUserAgent },
                                            )
                                            showCustomUserAgentDialog = true
                                        } else {
                                            userAgentIndex = index
                                        }
                                    },
                                )
                                SkipiSpinnerPreference(
                                    title = stringResource(Res.string.subscription_device_headers),
                                    summary = stringResource(Res.string.subscription_device_headers_summary),
                                    items = SubscriptionDeviceHeadersMode.entries.map { mode ->
                                        DropdownItem(text = deviceHeadersModeTitle(mode))
                                    },
                                    selectedIndex = SubscriptionDeviceHeadersMode.entries.indexOf(deviceHeadersChoice),
                                    onSelectedIndexChange = { index ->
                                        deviceHeadersChoice = SubscriptionDeviceHeadersMode.entries[index]
                                    },
                                )
                            }
                            CustomUserAgentDialog(
                                show = showCustomUserAgentDialog,
                                state = customUserAgentDraftState,
                                onDismissRequest = { showCustomUserAgentDialog = false },
                                onSave = {
                                    customUserAgent = customUserAgentDraftState.text.toString().trim()
                                        .ifBlank { defaultUserAgent }
                                    userAgentIndex = customUserAgentIndex
                                    showCustomUserAgentDialog = false
                                },
                            )
                        }
                    }
                }
                if (isEditing && !builtIn && onDelete != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (confirmDeletion) {
                                    showDeleteConfirmation = true
                                } else {
                                    onDelete(group)
                                    onDismissRequest()
                                }
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        SkipiIcon(
                            imageVector = MiuixIcons.Delete,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(Res.string.subscription_delete),
                            color = MiuixTheme.colorScheme.error,
                            style = MiuixTheme.textStyles.body1.copy(fontWeight = themedFontWeight(FontWeight.Medium)),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = stringResource(Res.string.common_cancel),
                        onClick = onDismissRequest,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(Res.string.common_save),
                        onClick = { saveGroup() },
                        enabled = validateSubscriptionGroupDraft(url.trim(), interval) != SubscriptionGroupDraftIssue.InvalidInterval,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
    if (showDeleteConfirmation && group != null && onDelete != null) {
        DeleteConfirmationDialog(
            show = true,
            title = if (isManual) {
                stringResource(Res.string.subscription_delete_group)
            } else {
                stringResource(Res.string.subscription_delete_group)
            },
            onDismissRequest = { showDeleteConfirmation = false },
            onConfirm = {
                showDeleteConfirmation = false
                onDelete(group)
                onDismissRequest()
            },
        )
    }
    HttpSubscriptionWarningDialog(
        show = showHttpSubscriptionWarning,
        onDismissRequest = { showHttpSubscriptionWarning = false },
        onConfirm = { saveGroup(allowPlainHttp = true) },
    )
}

/** Groups related switches and pickers on one quiet surface so the long form reads as a few blocks. */
@Composable
private fun SubscriptionOptionsCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
        content = content,
    )
}

@Composable
private fun HttpSubscriptionWarningDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    WarningConfirmDialog(
        show = show,
        title = stringResource(Res.string.subscription_http_warning_title),
        summary = stringResource(Res.string.subscription_http_warning_message),
        dismissText = stringResource(Res.string.common_cancel),
        confirmText = stringResource(Res.string.subscription_http_warning_confirm),
        onDismissRequest = onDismissRequest,
        onConfirm = onConfirm,
    )
}

@Composable
private fun CustomUserAgentDialog(
    show: Boolean,
    state: TextFieldState,
    onDismissRequest: () -> Unit,
    onSave: () -> Unit,
) {
    AppWindowDialog(
        show = show,
        title = stringResource(Res.string.subscription_custom_user_agent),
        onDismissRequest = onDismissRequest,
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                TextField(
                    state = state,
                    label = stringResource(Res.string.subscription_custom_user_agent),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(
                        text = stringResource(Res.string.common_cancel),
                        onClick = onDismissRequest,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(20.dp))
                    TextButton(
                        text = stringResource(Res.string.common_save),
                        onClick = onSave,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
    )
}

@Composable
fun SubscriptionGroupCard(
    group: SubscriptionGroupUiState,
    onToggle: (Boolean) -> Unit,
    onUpdate: (() -> Unit)?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    isUpdating: Boolean = false,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        colors = CardDefaults.defaultColors(
            color = MiuixTheme.colorScheme.surface,
            contentColor = MiuixTheme.colorScheme.onSurface,
        ),
        insideMargin = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.name,
                    fontSize = 18.sp,
                    fontWeight = themedFontWeight(FontWeight.SemiBold),
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = group.url.ifBlank {
                        stringResource(Res.string.subscription_manual_group)
                    },
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (group.url.isNotBlank()) {
                    if (group.updateInterval.isNotBlank()) {
                        Text(
                            text = stringResource(Res.string.subscription_update_interval)
                                .formatTemplate("interval" to group.updateInterval),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Text(
                        text = stringResource(Res.string.subscription_user_agent_value)
                            .formatTemplate("userAgent" to group.userAgent),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Switch(
                checked = group.enabled,
                enabled = !group.builtIn,
                onCheckedChange = onToggle,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onUpdate != null) {
                IconButton(
                    onClick = onUpdate,
                    enabled = !isUpdating,
                ) {
                    if (isUpdating) {
                        val updatingDescription = stringResource(Res.string.subscription_update_group)
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .semantics { contentDescription = updatingDescription },
                            contentAlignment = Alignment.Center,
                        ) {
                            InfiniteProgressIndicator(
                                color = MiuixTheme.colorScheme.primary,
                                size = 20.dp,
                                strokeWidth = 2.dp,
                            )
                        }
                    } else {
                        SkipiIcon(
                            imageVector = MiuixIcons.Refresh,
                            contentDescription = stringResource(Res.string.subscription_update_group),
                            fallbackTint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            IconButton(onClick = onEdit) {
                SkipiIcon(
                    imageVector = MiuixIcons.Edit,
                    contentDescription = stringResource(Res.string.subscription_edit_group),
                    fallbackTint = MiuixTheme.colorScheme.onSurface,
                )
            }
            IconButton(
                onClick = onDelete,
                enabled = !group.builtIn,
            ) {
                SkipiIcon(
                    imageVector = MiuixIcons.Delete,
                    contentDescription = stringResource(Res.string.subscription_delete_group),
                    tint = if (group.builtIn) MiuixTheme.colorScheme.disabledOnSecondaryVariant else Color.Unspecified,
                )
            }
        }
    }
}

@Composable
private fun deviceHeadersModeTitle(mode: SubscriptionDeviceHeadersMode): String = stringResource(
    when (mode) {
        SubscriptionDeviceHeadersMode.Default -> Res.string.subscription_device_headers_default
        SubscriptionDeviceHeadersMode.Enabled -> Res.string.subscription_device_headers_enabled
        SubscriptionDeviceHeadersMode.Disabled -> Res.string.subscription_device_headers_disabled
    },
)

/** An empty field shows its label where the address goes, in one line with the hint; next to an address it is only the name. */
internal fun subscriptionUrlLabel(url: String): StringResource =
    if (url.isBlank()) Res.string.subscription_url_empty else Res.string.subscription_url

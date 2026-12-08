// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.home.sections

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.skipi.app.home.ProxyGroupSummary
import app.skipi.app.home.ProxyHomeServerSection
import app.skipi.app.home.ProxyServerSummary
import app.skipi.ui.components.AppWindowDialog
import app.skipi.ui.components.SkipiIcon
import app.skipi.ui.components.SkipiMenu
import app.skipi.ui.components.SkipiMenuIcons
import app.skipi.ui.components.SkipiMenuItem
import app.skipi.ui.components.SkipiMenuSection
import app.skipi.ui.home.MenuMoveArrows
import app.skipi.ui.resources.Res
import app.skipi.ui.resources.common_cancel
import app.skipi.ui.resources.common_close
import app.skipi.ui.resources.home_section_follow_settings
import app.skipi.ui.resources.home_section_follow_text
import app.skipi.ui.resources.home_section_follow_title
import app.skipi.ui.resources.common_save
import app.skipi.ui.resources.home_section_delete
import app.skipi.ui.resources.home_section_edit
import app.skipi.ui.resources.home_section_edit_title
import app.skipi.ui.resources.home_section_emoji_hint
import app.skipi.ui.resources.home_section_hide
import app.skipi.ui.resources.home_section_icons_flags
import app.skipi.ui.resources.home_section_icons_general
import app.skipi.ui.resources.home_section_icons_services
import app.skipi.ui.resources.home_section_move_down
import app.skipi.ui.resources.home_section_move_up
import app.skipi.ui.resources.home_section_new
import app.skipi.ui.resources.home_section_new_title
import app.skipi.ui.resources.home_section_none
import app.skipi.ui.resources.home_section_reset
import app.skipi.ui.resources.home_section_title_hint
import app.skipi.ui.resources.home_server_move_to_section
import app.skipi.ui.theme.SkipiTheme
import features.subscription.SubscriptionSectionEdits
import features.subscription.SubscriptionSectionLimits
import features.subscription.withSectionMoved
import features.subscription.withSectionRemoved
import features.subscription.withServerMoved
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField

/** Opens the "move to section" picker for a server; null where the list's sections cannot be changed. */
internal val LocalMoveServerToSection = compositionLocalOf<((ProxyServerSummary) -> Unit)?> { null }

/** The section dialog Home has open. */
internal sealed interface SectionDialog {
    data class MoveServer(val server: ProxyServerSummary) : SectionDialog

    /** Editing section [sectionId], or a new one when it is null that takes [server] when there is one. */
    data class Editor(
        val sectionId: String?,
        val title: String,
        val icon: String,
        val server: ProxyServerSummary? = null,
    ) : SectionDialog

    /** The sections follow the provider: changing them starts in the subscription's settings. */
    data object FollowingProvider : SectionDialog
}

/** A section header that opens its menu on a long press. */
@Composable
internal fun EditableSectionHeader(
    section: ProxyHomeServerSection,
    index: Int,
    count: Int,
    group: ProxyGroupSummary,
    shownOrder: List<String>,
    onToggle: () -> Unit,
    onOpenDialog: (SectionDialog) -> Unit,
    onSave: (SubscriptionSectionEdits) -> Unit,
    dragHandle: Modifier? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val edits = group.sectionEdits
    Box {
        SectionHeaderRow(section = section, onToggle = onToggle, onLongClick = { menuExpanded = true }, dragHandle = dragHandle)
        if (menuExpanded) {
            val actionIds = sectionMenuActionIds(section, index, count, edited = !edits.copy(expanded = emptyMap(), followProvider = true).isEmpty)
            fun run(actionId: String) {
                menuExpanded = false
                when (actionId) {
                    "edit" -> onOpenDialog(SectionDialog.Editor(section.id, section.title, section.icon))
                    "move-up" -> onSave(edits.withSectionMoved(shownOrder, section.id, -1))
                    "move-down" -> onSave(edits.withSectionMoved(shownOrder, section.id, 1))
                    "hide", "delete" -> onSave(edits.withSectionRemoved(section.id))
                    // Which sections are open is not an arrangement, and the provider's layout stays off: a reset keeps both.
                    "reset" -> onSave(SubscriptionSectionEdits(expanded = edits.expanded, followProvider = false))
                }
            }
            // Up and down are arrows at the bottom, as in a server's menu.
            val moves = actionIds.filter { it == "move-up" || it == "move-down" }
            val items = (actionIds - moves.toSet()).map { actionId ->
                SkipiMenuItem(
                    title = sectionMenuActionTitle(actionId),
                    icon = sectionMenuActionIcon(actionId),
                    key = actionId,
                    destructive = actionId == "delete",
                    onClick = { run(actionId) },
                )
            }
            SkipiMenu(
                expanded = true,
                onDismissRequest = { menuExpanded = false },
                sections = listOf(SkipiMenuSection(items)),
                closeOnSelection = true,
                footer = if (moves.isEmpty()) null else {
                    { MenuMoveArrows(moves, title = { sectionMenuActionTitle(it) }, onClick = ::run) }
                },
            )
        }
    }
}

@Composable
private fun sectionMenuActionTitle(id: String): String = stringResource(
    when (id) {
        "edit" -> Res.string.home_section_edit
        "move-up" -> Res.string.home_section_move_up
        "move-down" -> Res.string.home_section_move_down
        "hide" -> Res.string.home_section_hide
        "delete" -> Res.string.home_section_delete
        else -> Res.string.home_section_reset
    },
)

private fun sectionMenuActionIcon(id: String) = when (id) {
    "edit" -> SkipiMenuIcons.Edit
    "move-up" -> SkipiMenuIcons.MoveUp
    "move-down" -> SkipiMenuIcons.MoveDown
    "hide" -> SkipiMenuIcons.Invalid
    "delete" -> SkipiMenuIcons.Delete
    else -> SkipiMenuIcons.Restart
}

/** The open section dialog, if any: the picker of a server's section or the section editor. */
@Composable
internal fun SectionDialogs(
    dialog: SectionDialog?,
    group: ProxyGroupSummary,
    onOpenDialog: (SectionDialog?) -> Unit,
    onSave: (SubscriptionSectionEdits) -> Unit,
    onOpenSettings: (() -> Unit)? = null,
) {
    when (dialog) {
        SectionDialog.FollowingProvider -> FollowingProviderDialog(onDismiss = { onOpenDialog(null) }, onOpenSettings = onOpenSettings?.let { open ->
            {
                onOpenDialog(null)
                open()
            }
        })
        is SectionDialog.MoveServer -> MoveServerDialog(dialog.server, group, onOpenDialog, onSave)
        is SectionDialog.Editor -> SectionEditorDialog(dialog, group, onDismiss = { onOpenDialog(null) }, onSave = { edits ->
            onOpenDialog(null)
            onSave(edits)
        })
        null -> Unit
    }
}

@Composable
private fun FollowingProviderDialog(onDismiss: () -> Unit, onOpenSettings: (() -> Unit)?) {
    AppWindowDialog(
        show = true,
        title = stringResource(Res.string.home_section_follow_title),
        summary = stringResource(Res.string.home_section_follow_text),
        onDismissRequest = onDismiss,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = SkipiTheme.spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = stringResource(Res.string.common_close),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            if (onOpenSettings != null) {
                TextButton(
                    text = stringResource(Res.string.home_section_follow_settings),
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MoveServerDialog(
    server: ProxyServerSummary,
    group: ProxyGroupSummary,
    onOpenDialog: (SectionDialog?) -> Unit,
    onSave: (SubscriptionSectionEdits) -> Unit,
) {
    val targets = remember(group.sections, group.sectionEdits) { sectionMoveTargets(group.sections, group.sectionEdits) }
    val serverId = server.id.toIntOrNull()
    fun moveTo(sectionId: String) {
        onOpenDialog(null)
        if (serverId != null) onSave(group.sectionEdits.withServerMoved(serverId, server.title, sectionId))
    }
    AppWindowDialog(
        show = true,
        title = stringResource(Res.string.home_server_move_to_section),
        summary = server.title,
        onDismissRequest = { onOpenDialog(null) },
    ) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            SectionChoiceRow(icon = "", title = stringResource(Res.string.home_section_none)) { moveTo("") }
            targets.forEach { target -> SectionChoiceRow(target.icon, target.title) { moveTo(target.id) } }
            SectionChoiceRow(icon = "", title = stringResource(Res.string.home_section_new), add = true) {
                onOpenDialog(SectionDialog.Editor(sectionId = null, title = "", icon = "", server = server))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = SkipiTheme.spacing.small), horizontalArrangement = Arrangement.End) {
            TextButton(text = stringResource(Res.string.common_cancel), onClick = { onOpenDialog(null) })
        }
    }
}

@Composable
private fun SectionChoiceRow(icon: String, title: String, add: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = SkipiTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (add) {
            SkipiIcon(SkipiMenuIcons.Add, contentDescription = null, tint = SkipiTheme.colors.accent)
        } else {
            SectionIcon(icon)
        }
        Spacer(Modifier.width(SkipiTheme.spacing.medium))
        Text(
            text = title,
            style = SkipiTheme.typography.bodyLarge,
            color = if (add) SkipiTheme.colors.accent else SkipiTheme.colors.onSurface,
            maxLines = 1,
        )
    }
}

private enum class IconTab { Services, General, Flags }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionEditorDialog(
    dialog: SectionDialog.Editor,
    group: ProxyGroupSummary,
    onDismiss: () -> Unit,
    onSave: (SubscriptionSectionEdits) -> Unit,
) {
    var title by remember(dialog) { mutableStateOf(dialog.title) }
    var icon by remember(dialog) { mutableStateOf(dialog.icon) }
    var emoji by remember(dialog) {
        mutableStateOf(if (sectionIconKind(dialog.icon) is SectionIconKind.Emoji) dialog.icon else "")
    }
    var tab by remember(dialog) { mutableStateOf(IconTab.Services) }
    val result = sectionEditorResult(
        edits = group.sectionEdits,
        providerSections = group.sections,
        sectionId = dialog.sectionId,
        title = title,
        icon = icon,
        serverId = dialog.server?.id,
        serverName = dialog.server?.title,
    )
    AppWindowDialog(
        show = true,
        title = stringResource(if (dialog.sectionId == null) Res.string.home_section_new_title else Res.string.home_section_edit_title),
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SkipiTheme.spacing.small)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionIcon(icon, size = 32.dp)
                Spacer(Modifier.width(SkipiTheme.spacing.medium))
                TextField(
                    value = title,
                    onValueChange = { title = it.take(SubscriptionSectionLimits.MaxTitleLength) },
                    label = stringResource(Res.string.home_section_title_hint),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(SkipiTheme.spacing.small)) {
                IconTab.entries.forEach { entry ->
                    val selected = entry == tab
                    Text(
                        text = stringResource(
                            when (entry) {
                                IconTab.Services -> Res.string.home_section_icons_services
                                IconTab.General -> Res.string.home_section_icons_general
                                IconTab.Flags -> Res.string.home_section_icons_flags
                            },
                        ),
                        style = SkipiTheme.typography.labelLarge,
                        color = if (selected) SkipiTheme.colors.accent else SkipiTheme.colors.onSurfaceVariant,
                        modifier = Modifier
                            .border(1.dp, if (selected) SkipiTheme.colors.accent else Color.Transparent, RoundedCornerShape(50))
                            .clickable { tab = entry }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            val choices = when (tab) {
                IconTab.Services -> SectionIconNames.brands
                IconTab.General -> SectionIconNames.general
                IconTab.Flags -> SectionFlagCodes.map { "flag:$it" }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                choices.forEach { choice ->
                    val selected = choice == icon
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .border(2.dp, if (selected) SkipiTheme.colors.accent else Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable {
                                icon = if (selected) "" else choice
                                emoji = ""
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        SectionIcon(choice, size = 28.dp)
                    }
                }
            }
            TextField(
                value = emoji,
                onValueChange = { typed ->
                    emoji = typed.take(16)
                    icon = emoji.trim()
                },
                label = stringResource(Res.string.home_section_emoji_hint),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(text = stringResource(Res.string.common_cancel), onClick = onDismiss)
                Spacer(Modifier.width(12.dp))
                TextButton(
                    text = stringResource(Res.string.common_save),
                    enabled = result != null,
                    onClick = { result?.let(onSave) },
                )
            }
        }
    }
}

/** The flags the picker offers; a provider may name any other country in its manifest. */
private val SectionFlagCodes = listOf(
    "ru", "us", "de", "nl", "fi", "se", "fr", "gb", "pl", "ee", "lv", "lt", "tr", "kz", "ua", "by", "am", "ge",
    "ch", "at", "it", "es", "cz", "no", "ae", "il", "in", "jp", "kr", "sg", "hk", "tw", "ca", "br", "au",
)

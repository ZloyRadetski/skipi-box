// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.ui.config

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.skipi.app.config.TrafficConfigEditorController
import app.skipi.app.config.TrafficConfigEditorProfileStore
import app.skipi.app.config.TrafficConfigEditorResult
import features.config.RoutingTable
import features.config.RoutingTableEntry
import features.config.RoutingTableRow
import features.config.ShadowrocketRule
import features.config.TrafficConfigState

/** How long an edit rests before it is written, so a burst of typing is one write. */
private const val EditPauseMillis = 450L

/**
 * What the routing table has open: nothing, one rule, a rule that is not saved yet, or the FINAL row. It lives apart
 * from the table so that it survives the host showing the server picker in place of the table.
 */
@Stable
class SkipiRoutingTableState internal constructor() {
    var selectedLine: Int? by mutableStateOf(null)
        private set
    var isNew: Boolean by mutableStateOf(false)
        private set
    var isFinalSelected: Boolean by mutableStateOf(false)
        private set
    /** The open rule does not fit the table, so it is edited as a rule by the host. */
    var isComplex: Boolean by mutableStateOf(false)
        private set
    var draft: RoutingTableRow by mutableStateOf(RoutingTableRow())
        private set
    var query: String by mutableStateOf("")
    /** Values the last save had to leave out. */
    var unwritable: List<String> by mutableStateOf(emptyList())
        private set

    /** Identity of the open editor: its text fields start again only when this changes. */
    internal var editorKey by mutableIntStateOf(0)
        private set
    internal var version by mutableIntStateOf(0)
        private set
    private var pending by mutableStateOf(false)
    private var immediate = false

    /** Writes the open edit through the table that shows this state; set while the table is on screen. */
    private var flusher: (() -> Unit)? = null

    internal fun attachFlusher(flusher: (() -> Unit)?) {
        this.flusher = flusher
    }

    /** Drops an edit still waiting out its pause: the rule it belongs to is going away. */
    internal fun discardPending() {
        pending = false
    }

    /** Saves an edit still waiting out its pause, so switching rows, adding, closing or moving cannot drop it. */
    internal fun flushPending() {
        if (pending) flusher?.invoke()
    }

    val hasEditor: Boolean
        get() = isNew || selectedLine != null || isFinalSelected

    fun select(entry: RoutingTableEntry) {
        open(selectedLine = entry.lineNumber, row = entry.row ?: RoutingTableRow(policy = entry.rule.policy), complex = entry.row == null)
    }

    fun selectFinal(rule: ShadowrocketRule?) {
        open(selectedLine = null, row = RoutingTableRow(policy = rule?.policy ?: "PROXY"), final = true)
    }

    fun startNew() {
        open(selectedLine = null, row = RoutingTableRow(), isNew = true)
    }

    fun close() {
        open(selectedLine = null, row = RoutingTableRow())
    }

    /** The policy chosen in the host's server picker for the open rule. */
    fun applyPolicy(policy: String) = change(immediate = true) { it.copy(policy = policy) }

    internal fun change(immediate: Boolean = false, transform: (RoutingTableRow) -> RoutingTableRow) {
        if (isComplex) return
        draft = transform(draft)
        pending = true
        this.immediate = immediate
        version++
    }

    internal fun delayMillis(): Long = if (immediate) 0L else EditPauseMillis

    internal fun hasPendingEdit(): Boolean = pending

    internal fun moved(toLine: Int) {
        selectedLine = toLine
    }

    internal fun reconcile(table: RoutingTable) {
        val line = selectedLine ?: return
        if (table.entries.none { it.lineNumber == line }) close()
    }

    internal fun flush(profileId: Int, controller: TrafficConfigEditorController) {
        if (!pending) return
        pending = false
        if (isFinalSelected) {
            controller.setRoutingFinalPolicy(profileId, draft.policy)
            return
        }
        // A rule without any condition cannot be written; it stays open until it has one.
        if (!draft.hasConditions) return
        val saved = controller.saveRoutingRow(profileId, if (isNew) null else selectedLine, draft)
        if (saved.result == TrafficConfigEditorResult.Saved) {
            saved.lineNumber?.let { selectedLine = it }
            isNew = false
            unwritable = saved.unwritable
        }
    }

    private fun open(
        selectedLine: Int?,
        row: RoutingTableRow,
        complex: Boolean = false,
        final: Boolean = false,
        isNew: Boolean = false,
    ) {
        flushPending()
        this.selectedLine = selectedLine
        this.isNew = isNew
        isFinalSelected = final
        isComplex = complex
        draft = row
        unwritable = emptyList()
        pending = false
        editorKey++
    }
}

/**
 * The working copy of a profile behind the routing table. Edits land here, and the profile is written once by [apply],
 * because every write of a profile restarts a running tunnel.
 */
@Stable
class SkipiRoutingTableDraft internal constructor(
    initial: TrafficConfigState,
    internal var target: TrafficConfigEditorController,
) {
    /** The profile with the edits that are not applied yet. */
    var profile: TrafficConfigState by mutableStateOf(initial)
        private set
    private var applied by mutableStateOf(initial.rawConfig)

    /** Runs the operations of the table against the working copy. */
    val controller = TrafficConfigEditorController(
        TrafficConfigEditorProfileStore { profileId, transform ->
            if (profileId == profile.id) profile = transform(profile)
            profileId == profile.id
        },
    )

    val hasChanges: Boolean
        get() = profile.rawConfig != applied

    /** Writes the open edit and the working copy to the profile; does nothing when there is nothing new. */
    fun apply(state: SkipiRoutingTableState) {
        state.flush(profile.id, controller)
        if (!hasChanges) return
        val document = profile.rawConfig
        if (target.saveRuleDocument(profile.id, document) == TrafficConfigEditorResult.Saved) applied = document
    }

    /** Follows the profile; edits that are not applied yet stay on top of it. */
    internal fun sync(latest: TrafficConfigState) {
        profile = if (hasChanges) latest.copy(rawConfig = profile.rawConfig) else latest
        applied = latest.rawConfig
    }
}

@Composable
fun rememberSkipiRoutingTableDraft(
    profile: TrafficConfigState,
    controller: TrafficConfigEditorController,
): SkipiRoutingTableDraft {
    val draft = remember(profile.id) { SkipiRoutingTableDraft(profile, controller) }
    SideEffect { draft.target = controller }
    LaunchedEffect(draft, profile) { draft.sync(profile) }
    return draft
}

@Composable
fun rememberSkipiRoutingTableState(profileId: Int): SkipiRoutingTableState = remember(profileId) { SkipiRoutingTableState() }

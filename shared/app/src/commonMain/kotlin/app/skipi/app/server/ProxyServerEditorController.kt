// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.server

import engine.network.NetworkDefaults
import features.proxy.server.model.AmneziaWg
import features.proxy.server.model.StrategyGroup
import features.proxy.server.model.effectiveFilterGroupIds
import features.proxy.server.model.effectiveWholeGroupIds
import features.proxy.server.model.ProxyServer
import features.proxy.server.model.ProxyServerValidationIssue
import features.proxy.server.model.encodePersistedProxyServer

/** Result of validating a proxy-server draft before a save. */
sealed interface ProxyServerEditorSaveDecision {
    data class Reject(val issue: ProxyServerValidationIssue, val fullValidation: Boolean) : ProxyServerEditorSaveDecision
    data class ConfirmFullValidation(val issues: List<ProxyServerValidationIssue>) : ProxyServerEditorSaveDecision
    data object Save : ProxyServerEditorSaveDecision
}

/** Shared save/discard policy; hosts retain draft persistence and navigation ownership. */
object ProxyServerEditorController {
    /** Removes duplicate membership IDs while preserving their original order. */
    fun normalizeStrategyGroupMemberIds(serverIds: Iterable<Int>): List<Int> = serverIds.distinct()

    /**
     * Whether [draft] differs from [original]. A new or duplicated record ([isNewRecord]) is compared as it is, so
     * that leaving it still offers to save it; an existing one ignores what the editor fills in on its own.
     */
    fun hasChanges(original: ProxyServer<*>, draft: ProxyServer<*>, isNewRecord: Boolean = false): Boolean {
        val before = if (isNewRecord) original else original.asShownByEditor()
        val after = if (isNewRecord) draft else draft.asShownByEditor()
        return try {
            before.encodePersistedProxyServer() != after.encodePersistedProxyServer()
        } catch (_: Throwable) {
            before != after
        }
    }

    /** The group editor fills these in by itself on opening, so they must not read as the user's edit. */
    private fun ProxyServer<*>.asShownByEditor(): ProxyServer<*> = if (this !is StrategyGroup) this else copy(
        probeUrl = probeUrl.ifBlank { NetworkDefaults.CONNECTIVITY_CHECK_URL },
        wholeGroupIds = effectiveWholeGroupIds(),
        filterGroupIds = effectiveFilterGroupIds(),
        subscriptionGroupId = null,
    )

    fun requestSave(draft: ProxyServer<*>): ProxyServerEditorSaveDecision {
        draft.validateBasic().firstOrNull()?.let {
            return ProxyServerEditorSaveDecision.Reject(it, fullValidation = false)
        }
        val fullIssues = draft.validateFull()
        if (fullIssues.isEmpty()) return ProxyServerEditorSaveDecision.Save
        if (draft is AmneziaWg) return ProxyServerEditorSaveDecision.Reject(fullIssues.first(), fullValidation = true)
        return ProxyServerEditorSaveDecision.ConfirmFullValidation(fullIssues)
    }
}

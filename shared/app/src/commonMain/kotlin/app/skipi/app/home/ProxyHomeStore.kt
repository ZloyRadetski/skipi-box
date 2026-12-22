// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.app.home

import features.subscription.isSectionExpanded
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Shared Home reducer. It owns only search/group presentation and transient operation feedback;
 * host snapshots remain authoritative for all persisted and runtime data.
 */
class ProxyHomeStore(
    initialInput: ProxyHomeInput = ProxyHomeInput(),
    initialPresentation: ProxyHomePresentation = ProxyHomePresentation(),
    private val scope: CoroutineScope,
    private val effectHandler: ProxyHomeEffectHandler,
    /** The group that was open when the app last closed. It opens as soon as the host's groups contain it. */
    lastGroupId: String? = null,
    /** Called with every group the user opens, so the host can pass it back as [lastGroupId] next time. */
    private val onGroupSelected: (String) -> Unit = {},
) {
    /** Waits for its group: a host may load its groups after the screen is built. Null once applied or overridden. */
    private var groupToRestore: String? = lastGroupId?.takeIf { id -> initialInput.groups.none { it.id == id } }

    private val input = MutableStateFlow(initialInput)
    private val presentation = MutableStateFlow(
        initialPresentation.copy(
            selectedGroupId = when {
                lastGroupId == null -> initialPresentation.selectedGroupId
                groupToRestore == null -> lastGroupId
                // Until it arrives, and if it was deleted, the selected server's group is shown.
                else -> null
            },
            collapsedSubscriptionGroupIds = initialPresentation.collapsedSubscriptionGroupIds
                .filterTo(linkedSetOf()) { groupId -> initialInput.groups.any { it.id == groupId } },
        ),
    )
    private val transient = MutableStateFlow(ProxyHomeTransientState())

    private val catalogProjector = ProxyHomeCatalogProjector()
    private val mutableUiState = MutableStateFlow(
        createUiState(initialInput, presentation.value, transient.value),
    )

    /** State publication is synchronous so a gesture always observes the latest host snapshot. */
    val uiState: StateFlow<ProxyHomeUiState> = mutableUiState.asStateFlow()

    /** Host bridge only. Call from a collector/effect, never directly during composition. */
    fun updateInput(value: ProxyHomeInput) {
        val oldValue = input.value
        // The host rebuilds an equal input on every recomposition; recomputing the whole screen for it is wasted work.
        if (oldValue == value) return
        if (oldValue.statusMessage != value.statusMessage) {
            transient.update {
                it.copy(
                    localError = null,
                    localErrorMessage = null,
                    dismissedSourceMessage = null,
                    rejectedAction = null,
                )
            }
        }
        val currentPresentation = presentation.value
        val validGroupIds = value.groups.mapTo(hashSetOf()) { it.id }
        val prunedCollapsed = currentPresentation.collapsedSubscriptionGroupIds.filterTo(linkedSetOf()) { it in validGroupIds }
        val restoredGroupId = groupToRestore?.takeIf { it in validGroupIds }?.also { groupToRestore = null }
        val nextSelectedGroupId = if (restoredGroupId != null) {
            restoredGroupId
        } else if (currentPresentation.selectedGroupId != null && currentPresentation.selectedGroupId !in validGroupIds) {
            if (value.groups.isEmpty()) {
                currentPresentation.selectedGroupId
            } else {
                resolveSelectedGroupId(
                    source = value,
                    requestedGroupId = currentPresentation.selectedGroupId,
                    selectedServerId = value.selectedServerId,
                )
            }
        } else {
            currentPresentation.selectedGroupId
        }
        val remainingMarks = if (nextSelectedGroupId != currentPresentation.selectedGroupId) {
            emptySet()
        } else if (currentPresentation.markedServerIds.isEmpty()) {
            currentPresentation.markedServerIds
        } else {
            val serverIds = value.servers.mapTo(hashSetOf()) { it.id }
            currentPresentation.markedServerIds.filterTo(linkedSetOf()) { it in serverIds }
        }
        if (nextSelectedGroupId != currentPresentation.selectedGroupId ||
            prunedCollapsed != currentPresentation.collapsedSubscriptionGroupIds ||
            remainingMarks != currentPresentation.markedServerIds
        ) {
            presentation.value = currentPresentation.copy(
                selectedGroupId = nextSelectedGroupId,
                collapsedSubscriptionGroupIds = prunedCollapsed,
                markedServerIds = remainingMarks,
            )
        }
        input.value = value
        refreshUiState()
    }

    /** Dispatches one gesture. Platform work is invoked at most once through the effect handler. */
    fun dispatch(action: ProxyHomeAction) {
        when (action) {
            is ProxyHomeAction.SelectGroup -> selectGroup(action.groupId)
            is ProxyHomeAction.SetSearchQuery -> updatePresentation { current ->
                reduceProxyHomePresentation(current, action)
            }
            is ProxyHomeAction.SetSearchVisible -> {
                updatePresentation { current ->
                    reduceProxyHomePresentation(current, action, searchEnabled = input.value.searchEnabled)
                }
            }
            is ProxyHomeAction.ToggleSubscriptionExpanded -> toggleSubscriptionExpanded(action.groupId)
            is ProxyHomeAction.ToggleSection -> toggleSection(action.groupId, action.sectionId)
            ProxyHomeAction.DismissMessage -> dismissMessage()
            is ProxyHomeAction.ToggleServerMark -> toggleServerMark(action.serverId)
            ProxyHomeAction.MarkAllServers -> updatePresentation { current ->
                current.copy(markedServerIds = current.markedServerIds + uiState.value.servers.map { it.id })
            }
            ProxyHomeAction.ClearServerMarks -> clearServerMarks()
            else -> dispatchEffect(action)
        }
    }

    private fun selectGroup(groupId: String) {
        val currentInput = input.value
        if (currentInput.groups.none { it.id == groupId }) {
            updateTransient { it.copy(rejectedAction = null) }
            return
        }
        // Marks belong to the page they were made on: nothing out of sight may be deleted with them.
        if (groupId != uiState.value.selectedGroupId) clearServerMarks()
        updatePresentation { current ->
            reduceProxyHomePresentation(current, ProxyHomeAction.SelectGroup(groupId))
        }
        groupToRestore = null
        onGroupSelected(groupId)
    }

    private fun toggleServerMark(serverId: String) {
        if (input.value.servers.none { it.id == serverId }) return
        updatePresentation { current ->
            val marked = current.markedServerIds
            current.copy(markedServerIds = if (serverId in marked) marked - serverId else marked + serverId)
        }
    }

    private fun clearServerMarks() {
        updatePresentation { it.copy(markedServerIds = emptySet()) }
    }

    private fun toggleSubscriptionExpanded(groupId: String) {
        if (input.value.groups.none { it.id == groupId }) return
        updatePresentation { current ->
            val nextCollapsed = if (groupId in current.collapsedSubscriptionGroupIds) {
                current.collapsedSubscriptionGroupIds - groupId
            } else {
                current.collapsedSubscriptionGroupIds + groupId
            }
            current.copy(collapsedSubscriptionGroupIds = nextCollapsed)
        }
    }

    /**
     * Opens or closes a section at once, and keeps its state with the subscription when the host can: each save
     * carries every section opened or closed this session, so a save the host has not sent back yet is not lost.
     */
    private fun toggleSection(groupId: String, sectionId: String) {
        val group = input.value.groups.firstOrNull { it.id == groupId } ?: return
        val section = (group.sections + group.sectionEdits.own).firstOrNull { it.id == sectionId } ?: return
        val opened = presentation.value.expandedSectionIds[groupId].orEmpty()
        val open = !(opened[sectionId] ?: group.sectionEdits.isSectionExpanded(section))
        val nextOpened = opened + (sectionId to open)
        updatePresentation { current ->
            current.copy(expandedSectionIds = current.expandedSectionIds + (groupId to nextOpened))
        }
        if (ProxyHomeActionId.EditSections !in input.value.availableActions) return
        val edits = group.sectionEdits.copy(expanded = group.sectionEdits.expanded + nextOpened)
        if (edits == group.sectionEdits) return
        // Not through the busy gate: a quick second toggle must be saved too.
        val effect = ProxyHomeEffect.SetSectionEdits(groupId, edits)
        scope.launch {
            val failure = try {
                effectHandler.handle(effect).exceptionOrNull()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                failure
            }
            if (failure != null) {
                val platformMessage = failure.message?.takeIf(String::isNotBlank)
                updateTransient {
                    it.copy(
                        localError = if (platformMessage == null) ProxyHomeLocalError.OperationFailed else null,
                        localErrorMessage = platformMessage,
                    )
                }
            }
        }
    }

    private fun dismissMessage() {
        val sourceMessage = input.value.statusMessage
        updateTransient {
            it.copy(
                localError = null,
                localErrorMessage = null,
                rejectedAction = null,
                dismissedSourceMessage = sourceMessage ?: it.dismissedSourceMessage,
            )
        }
    }

    private fun dispatchEffect(action: ProxyHomeAction) {
        val actionId = checkNotNull(action.requiredActionId()) { "Local actions do not have a platform capability" }
        // Mirror the UI's busy gate at the store boundary. Tunnel toggles remain reentrant so a
        // second Power intent can reverse an in-flight reconnect, as the Desktop host supports.
        if (actionId != ProxyHomeActionId.ToggleTunnel && actionId in transient.value.actionCounts) return
        if (actionId !in input.value.availableActions) {
            updateTransient {
                it.copy(
                    localError = ProxyHomeLocalError.Unavailable,
                    localErrorMessage = null,
                    rejectedAction = actionId,
                )
            }
            return
        }
        if (!action.isAvailableVariant(input.value)) {
            updateTransient {
                it.copy(
                    localError = ProxyHomeLocalError.VariantUnavailable,
                    localErrorMessage = null,
                    rejectedAction = actionId,
                )
            }
            return
        }

        val currentUi = uiState.value
        val effect = action.toEffect(currentUi)
        updateTransient {
            it.withActionStarted(actionId).copy(
                localError = null,
                localErrorMessage = null,
                rejectedAction = null,
            )
        }

        if (action is ProxyHomeAction.DeleteServers || action is ProxyHomeAction.SetServersPinned) clearServerMarks()

        scope.launch {
            try {
                val result = effectHandler.handle(effect)
                result.exceptionOrNull()?.let { failure ->
                    val platformMessage = failure.message?.takeIf(String::isNotBlank)
                    updateTransient {
                        it.copy(
                            localError = if (platformMessage == null) ProxyHomeLocalError.OperationFailed else null,
                            localErrorMessage = platformMessage,
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                val platformMessage = failure.message?.takeIf(String::isNotBlank)
                updateTransient {
                    it.copy(
                        localError = if (platformMessage == null) ProxyHomeLocalError.OperationFailed else null,
                        localErrorMessage = platformMessage,
                    )
                }
            } finally {
                updateTransient { it.withActionFinished(actionId) }
            }
        }
    }

    private fun updatePresentation(transform: (ProxyHomePresentation) -> ProxyHomePresentation) {
        presentation.update(transform)
        refreshUiState()
    }

    private fun updateTransient(transform: (ProxyHomeTransientState) -> ProxyHomeTransientState) {
        transient.update(transform)
        refreshUiState()
    }

    private fun refreshUiState() {
        mutableUiState.value = createUiState(input.value, presentation.value, transient.value)
    }

    private fun createUiState(
        source: ProxyHomeInput,
        local: ProxyHomePresentation,
        operations: ProxyHomeTransientState,
    ): ProxyHomeUiState {
        val selectedServerId = source.selectedServerId
        val selectedGroupId = resolveSelectedGroupId(
            source = source,
            requestedGroupId = local.selectedGroupId,
            selectedServerId = selectedServerId,
        )
        val visibleQuery = local.searchQuery.trim()
        val isSearchActive = source.searchEnabled && visibleQuery.isNotEmpty()

        val catalog = catalogProjector.catalogProjection(
            source = source,
            query = if (isSearchActive) visibleQuery else "",
            selectedServerId = selectedServerId,
            collapsedGroupIds = local.collapsedSubscriptionGroupIds,
            expandedSectionIds = local.expandedSectionIds,
        )
        val processedServers = catalog.processedServers
        val pages = catalog.pages

        val selectedPage = pages.firstOrNull { it.group.id == selectedGroupId }
        val projectionServers = selectedPage?.servers ?: if (source.groups.isEmpty()) {
            processedServers
        } else {
            emptyList()
        }
        val projectionSubscription = selectedPage?.subscription

        val effectiveStatusMessage = when {
            operations.localErrorMessage != null -> operations.localErrorMessage
            operations.localError != null -> null
            source.statusMessage == operations.dismissedSourceMessage -> null
            else -> source.statusMessage
        }
        val effectiveStatusError = operations.localError != null || operations.localErrorMessage != null ||
            (source.statusMessage != operations.dismissedSourceMessage && source.isStatusError)

        val selectedServer = source.servers.firstOrNull { it.id == selectedServerId }
        val title = when {
            selectedServerId == source.selectedServerId && source.selectedServerTitle.isNotBlank() -> source.selectedServerTitle
            selectedServer != null -> selectedServer.title
            else -> source.selectedServerTitle
        }

        return ProxyHomeUiState(
            tunnelSnapshot = source.tunnelSnapshot,
            connectedSince = source.connectedSince,
            selectedServerId = selectedServerId,
            selectedServer = selectedServer?.copy(selected = true),
            selectedServerTitle = title,
            activeProfileName = source.activeProfileName,
            canToggleTunnel = source.canToggleTunnel,
            tunnelBusy = source.tunnelBusy,
            groups = source.groups,
            selectedGroupId = selectedGroupId,
            servers = projectionServers,
            subscription = projectionSubscription,
            pages = pages,
            isTestingLatency = source.isTestingLatency,
            searchQuery = local.searchQuery,
            // The search field is shown whenever the Appearance setting allows it.
            isSearchVisible = source.searchEnabled,
            searchEnabled = source.searchEnabled,
            subscriptionSwipeEnabled = source.subscriptionSwipeEnabled,
            displayOptions = source.displayOptions,
            sortMode = source.sortMode,
            runtimeOutboundMetric = source.runtimeOutboundMetric,
            tunnelIp = source.tunnelIp,
            statusMessage = effectiveStatusMessage,
            isStatusError = effectiveStatusError,
            localError = operations.localError,
            availableActions = source.availableActions,
            availableImportSources = source.availableImportSources,
            availableCopyFormats = source.availableCopyFormats,
            availableServerKinds = source.availableServerKinds,
            availableServerTools = source.availableServerTools,
            busyActions = operations.actionCounts.keys,
            rejectedAction = operations.rejectedAction,
            markedServerIds = local.markedServerIds,
        )
    }

    private fun resolveSelectedGroupId(
        source: ProxyHomeInput,
        requestedGroupId: String?,
        selectedServerId: String?,
    ): String? {
        if (source.groups.isEmpty()) return null
        if (requestedGroupId != null) {
            return source.groups.firstOrNull { it.id == requestedGroupId }?.id
                ?: source.groups.first().id
        }

        val selectedServer = source.servers.firstOrNull { it.id == selectedServerId }
        val serverGroup = selectedServer?.groupId?.let { groupId ->
            source.groups.firstOrNull { it.id == groupId && it.contains(selectedServer) }
        }
        if (serverGroup != null) return serverGroup.id

        val containingGroup = selectedServer?.let { server ->
            source.groups.firstOrNull { it.kind != ProxyHomeGroupKind.All && it.contains(server) }
                ?: source.groups.firstOrNull { it.contains(server) }
        }
        return containingGroup?.id ?: source.groups.first().id
    }

    private fun ProxyGroupSummary.contains(server: ProxyServerSummary): Boolean =
        serverIds?.contains(server.id) ?: (server.groupId == id)
}

private data class ProxyHomeTransientState(
    val localError: ProxyHomeLocalError? = null,
    val localErrorMessage: String? = null,
    val dismissedSourceMessage: String? = null,
    val rejectedAction: ProxyHomeActionId? = null,
    val actionCounts: Map<ProxyHomeActionId, Int> = emptyMap(),
) {
    fun withActionStarted(id: ProxyHomeActionId) = copy(actionCounts = actionCounts + (id to ((actionCounts[id] ?: 0) + 1)))

    fun withActionFinished(id: ProxyHomeActionId): ProxyHomeTransientState {
        val count = actionCounts[id] ?: return this
        val nextCounts = if (count <= 1) actionCounts - id else actionCounts + (id to count - 1)
        return copy(actionCounts = nextCounts)
    }
}

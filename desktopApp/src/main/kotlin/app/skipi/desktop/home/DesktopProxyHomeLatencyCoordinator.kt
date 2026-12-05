// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import app.skipi.app.home.ProxyHomeLatencyOperation
import kotlinx.coroutines.Job

/** Keeps Home latency selection and single-run state in the shared operation. */
internal class DesktopProxyHomeLatencyCoordinator<Target>(
    private val getAllTargets: () -> List<Target>,
    private val targetId: (Target) -> String,
    getGroupMemberIds: (groupId: String) -> Set<String>?,
    isHostBusy: () -> Boolean,
    private val launchTest: (targets: List<Target>, onFinished: () -> Unit) -> Job,
    onCancel: () -> Unit,
) {
    private val operation = ProxyHomeLatencyOperation(
        getAllTargets = getAllTargets,
        targetId = targetId,
        getGroupMemberIds = getGroupMemberIds,
        isHostBusy = isHostBusy,
        getModeAndDoneTemplate = { Unit to "" },
        launchTest = { targets, _, _, onFinished -> launchTest(targets, onFinished) },
        onCancel = onCancel,
    )

    val isBusy: Boolean get() = operation.isBusy

    fun testVisibleServers(serverIds: List<String>): Result<Unit> = operation.testVisibleServers(serverIds)

    /**
     * A ping of one server does not wait for other runs: several rows can be pinged one after another.
     * The host skips a server that is being measured already and cancels all runs together.
     */
    fun testServer(serverId: String): Result<Unit> = runCatching {
        launchTest(getAllTargets().filter { targetId(it) == serverId }) {}
        Unit
    }

    fun testGroup(groupId: String): Result<Unit> = operation.testGroup(groupId)

    fun cancel(): Result<Unit> = operation.cancel()
}

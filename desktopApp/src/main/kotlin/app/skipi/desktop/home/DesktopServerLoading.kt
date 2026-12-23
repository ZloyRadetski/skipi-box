// Copyright 2026, Radetski
// SPDX-License-Identifier: GPL-3.0

package app.skipi.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.skipi.app.model.SubscriptionCatalog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Decoding a large library takes long enough to delay the first window, so it runs in the background into
 * [DesktopStoredProxyServerCache]. False until then; true from then on, as later changes decode only what is new.
 * The raw library is read before this and stays complete, so writes made meanwhile lose nothing.
 */
@Composable
internal fun rememberDesktopServersDecoded(
    library: DesktopServerLibrary,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    decode: (DesktopStoredProxyServer) -> Unit = { it.decode() },
): Boolean {
    var decoded by remember { mutableStateOf(library.servers.isEmpty()) }
    if (!decoded) {
        LaunchedEffect(library) {
            withContext(dispatcher) {
                library.servers.forEach { stored ->
                    ensureActive()
                    decode(stored)
                }
            }
            decoded = true
        }
    }
    return decoded
}

/**
 * The repository over the host's library. Its server list stays empty until [serversDecoded], because building it
 * decodes every server; its writes always start from [readLibrary], the complete stored library.
 */
@Composable
internal fun rememberDesktopServerRepository(
    serversDecoded: Boolean,
    readLibrary: () -> DesktopServerLibrary,
    saveLibrary: (DesktopServerLibrary) -> Result<Unit>,
    publishLibrary: (DesktopServerLibrary) -> Unit,
): DesktopProxyServerRepository {
    val repository = remember {
        DesktopProxyServerRepository(
            initialLibrary = if (serversDecoded) readLibrary() else DesktopServerLibrary(),
            readLibrary = readLibrary,
            saveLibrary = saveLibrary,
            publishLibrary = publishLibrary,
        )
    }
    val library = readLibrary()
    LaunchedEffect(library, serversDecoded) { if (serversDecoded) repository.refresh(library) }
    return repository
}

/** The lists Home is built from, or their empty stand-ins while the servers are still being decoded. */
internal data class DesktopHomeLists(
    val servers: DesktopServerLibrary,
    val subscriptions: DesktopSubscriptionLibrary,
    val catalog: SubscriptionCatalog,
    val loaded: Boolean,
    val lastGroupStore: DesktopLastGroupStore?,
)

/**
 * Shows Home no lists until the servers are decoded. Subscriptions are held back too: deleting one whose servers
 * are not listed yet would leave the tunnel running on one of them. There is no group store either, so a group
 * missing from the unfinished lists does not replace the remembered one. Home starts over once loaded.
 */
@Composable
internal fun DesktopServerListsGate(
    serversDecoded: Boolean,
    lists: DesktopHomeLists,
    content: @Composable (DesktopHomeLists) -> Unit,
) {
    key(serversDecoded) {
        content(
            if (serversDecoded) lists else remember {
                DesktopHomeLists(
                    servers = DesktopServerLibrary(),
                    subscriptions = DesktopSubscriptionLibrary(),
                    catalog = SubscriptionCatalog(),
                    loaded = false,
                    lastGroupStore = null,
                )
            },
        )
    }
}
